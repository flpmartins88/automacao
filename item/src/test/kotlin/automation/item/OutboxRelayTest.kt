package automation.item

import automation.events.Type
import automation.item.config.OutboxProperties
import automation.item.domain.Item
import automation.item.domain.ItemService
import automation.item.infrastructure.ItemProducer
import automation.item.infrastructure.outbox.OutboxRelay
import automation.item.infrastructure.outbox.OutboxStatus
import automation.item.infrastructure.outbox.OutboxWriter
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.reactive.TransactionalOperator
import reactor.core.publisher.Mono
import reactor.test.StepVerifier
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class OutboxRelayTest : SpringBaseTest() {

    @Autowired
    private lateinit var itemService: ItemService

    @Autowired
    private lateinit var outboxWriter: OutboxWriter

    @Autowired
    private lateinit var transactionalOperator: TransactionalOperator

    @Autowired
    private lateinit var itemProducer: ItemProducer

    @Autowired
    private lateinit var outboxProperties: OutboxProperties

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @BeforeEach
    fun cleanUp() {
        outboxEventRepository.deleteAll().block()
        itemRepository.deleteAll().block()
        drainConsumer()
    }

    @Test
    fun `should rollback item creation when outbox write fails`() {
        val failingWriter = mock(OutboxWriter::class.java)
        `when`(failingWriter.enqueue(any(Item::class.java) ?: Item("tmp", 1L), any(Type::class.java) ?: Type.NEW))
            .thenReturn(Mono.error(RuntimeException("Outbox DB failure")))

        val service = ItemService(itemRepository, failingWriter, transactionalOperator)

        StepVerifier.create(service.create(Item(name = "Monitor", price = 1500)))
            .expectErrorMessage("Outbox DB failure")
            .verify()

        assertEquals(0L, itemRepository.count().block())
        assertEquals(0, outboxEventRepository.findAll().collectList().block()!!.size)
    }

    @Test
    fun `should persist pending event and publish with event-id header`() {
        val created = itemService.create(Item(name = "Headset", price = 800)).block()!!

        val pending = outboxEventRepository.findAll().collectList().block()!!
        assertEquals(1, pending.size)
        assertEquals(OutboxStatus.PENDING, pending[0].status)
        assertEquals(Type.NEW, pending[0].eventType)
        assertEquals(created.id, pending[0].aggregateId)

        val processed = flushOutbox()
        assertEquals(1, processed)

        val sent = outboxEventRepository.findAll().collectList().block()!!.single()
        assertEquals(OutboxStatus.SENT, sent.status)
        assertNotNull(sent.sentAt)

        val record = getConsumerRecord()
        assertEquals(created.id, record.value().id)
        assertEquals("Headset", record.value().name)
        assertEquals(Type.NEW, record.value().type)

        val eventIdHeader = record.headers().lastHeader(ItemProducer.EVENT_ID_HEADER)
        assertNotNull(eventIdHeader)
        assertEquals(sent.id.toString(), String(eventIdHeader.value(), StandardCharsets.UTF_8))
    }

    @Test
    fun `should publish events for same aggregate strictly in order`() {
        val created = itemService.create(Item(name = "Teclado v1", price = 1000)).block()!!
        itemService.update(created.id!!, Item(name = "Teclado v2", price = 1200)).block()!!

        val pending = outboxEventRepository.findAll().collectList().block()!!
        assertEquals(2, pending.size)
        assertEquals(Type.NEW, pending[0].eventType)
        assertEquals(Type.UPDATED, pending[1].eventType)

        assertEquals(1, flushOutbox())
        val first = getConsumerRecord()
        assertEquals(Type.NEW, first.value().type)
        assertEquals("Teclado v1", first.value().name)

        assertEquals(1, flushOutbox())
        val second = getConsumerRecord()
        assertEquals(Type.UPDATED, second.value().type)
        assertEquals("Teclado v2", second.value().name)
    }

    @Test
    fun `should retry with backoff and mark event as failed after max attempts`() {
        val baseTime = Instant.now()
        val clock = MutableClock(baseTime)
        val failingProducer = mock(ItemProducer::class.java)
        `when`(
            failingProducer.send(
                anyString(),
                anyLong(),
                any() ?: automation.events.item.ItemEvent.newBuilder().setId(1L).setName("x").setType(Type.NEW).build()
            )
        ).thenReturn(Mono.error(RuntimeException("Kafka down")))

        val testProps = OutboxProperties().apply {
            batchSize = 10
            maxAttempts = 3
            baseBackoffMs = 1000L
            leaseSeconds = 30L
        }
        val relay = OutboxRelay(outboxEventRepository, failingProducer, testProps, objectMapper, clock)

        val item = persist(Item(name = "Webcam", price = 500))
        outboxWriter.enqueue(item, Type.NEW).block()!!

        // Attempt 1
        clock.setInstant(baseTime.plusSeconds(1))
        assertEquals(1, relay.processPendingEvents().block())
        val afterAttempt1 = outboxEventRepository.findAll().collectList().block()!!.single()
        assertEquals(OutboxStatus.PENDING, afterAttempt1.status)
        assertEquals(1, afterAttempt1.attempts)
        assertTrue(afterAttempt1.nextAttemptAt.isAfter(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)))
        assertEquals("Kafka down", afterAttempt1.lastError)

        // Before backoff window expires, relay skips it
        assertEquals(0, relay.processPendingEvents().block())

        // Attempt 2
        clock.setInstant(clock.instant().plusSeconds(2))
        assertEquals(1, relay.processPendingEvents().block())
        val afterAttempt2 = outboxEventRepository.findAll().collectList().block()!!.single()
        assertEquals(OutboxStatus.PENDING, afterAttempt2.status)
        assertEquals(2, afterAttempt2.attempts)

        // Attempt 3 -> FAILED
        clock.setInstant(clock.instant().plusSeconds(3))
        assertEquals(1, relay.processPendingEvents().block())
        val afterAttempt3 = outboxEventRepository.findAll().collectList().block()!!.single()
        assertEquals(OutboxStatus.FAILED, afterAttempt3.status)
        assertEquals(3, afterAttempt3.attempts)
        assertEquals("Kafka down", afterAttempt3.lastError)
    }

    @Test
    fun `should requeue and publish processing event after lease expires`() {
        val item = persist(Item(name = "Cadeira", price = 2500))
        val enqueued = outboxWriter.enqueue(item, Type.NEW).block()!!

        val baseTime = Instant.now().plusSeconds(1)
        val clock = MutableClock(baseTime)
        val t0 = LocalDateTime.ofInstant(baseTime, ZoneOffset.UTC)
        val claimed = outboxEventRepository.claimPendingBatch(10, t0, t0.plusSeconds(30)).collectList().block()!!
        assertEquals(1, claimed.size)
        assertEquals(OutboxStatus.PROCESSING, claimed[0].status)

        val relay = OutboxRelay(outboxEventRepository, itemProducer, outboxProperties, objectMapper, clock)

        // Lease still active
        clock.setInstant(baseTime.plusSeconds(10))
        assertEquals(0, relay.processPendingEvents().block())

        // Lease expired -> requeued and sent
        clock.setInstant(baseTime.plusSeconds(35))
        assertEquals(1, relay.processPendingEvents().block())

        val sent = outboxEventRepository.findAll().collectList().block()!!.single()
        assertEquals(enqueued.id, sent.id)
        assertEquals(OutboxStatus.SENT, sent.status)

        val record = getConsumerRecord()
        assertEquals(item.id, record.value().id)
        assertEquals(Type.NEW, record.value().type)
    }

    @Test
    fun `should delete only sent events older than retention period`() {
        val now = LocalDateTime.now(Clock.systemUTC())
        val item1 = persist(Item(name = "Antigo", price = 100))
        val item2 = persist(Item(name = "Recente", price = 200))

        val oldEvent = outboxWriter.enqueue(item1, Type.NEW).block()!!
        val recentEvent = outboxWriter.enqueue(item2, Type.NEW).block()!!

        outboxEventRepository.markSent(oldEvent.id!!, now.minusDays(10)).block()
        outboxEventRepository.markSent(recentEvent.id!!, now.minusDays(1)).block()

        val deleted = outboxRelay.cleanupSentEvents().block()
        assertEquals(1L, deleted)

        val remaining = outboxEventRepository.findAll().collectList().block()!!
        assertEquals(1, remaining.size)
        assertEquals(recentEvent.id, remaining[0].id)
    }

    private class MutableClock(
        private var current: Instant,
        private val zone: ZoneId = ZoneOffset.UTC
    ) : Clock() {
        fun setInstant(instant: Instant) {
            current = instant
        }

        override fun getZone(): ZoneId = zone
        override fun withZone(zone: ZoneId): Clock = MutableClock(current, zone)
        override fun instant(): Instant = current
    }
}
