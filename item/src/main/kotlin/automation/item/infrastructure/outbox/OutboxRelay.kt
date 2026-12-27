package automation.item.infrastructure.outbox

import automation.events.item.ItemEvent
import automation.item.config.OutboxProperties
import automation.item.infrastructure.ItemProducer
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import reactor.core.publisher.Mono
import java.time.Clock
import java.time.LocalDateTime

@Component
class OutboxRelay(
    private val outboxEventRepository: OutboxEventRepository,
    private val itemProducer: ItemProducer,
    private val outboxProperties: OutboxProperties,
    private val objectMapper: ObjectMapper,
    private val clock: Clock
) {

    private val log = LoggerFactory.getLogger(OutboxRelay::class.java)

    fun processPendingEvents(): Mono<Int> {
        val now = LocalDateTime.now(clock)
        val leaseUntil = now.plusSeconds(outboxProperties.leaseSeconds)
        return outboxEventRepository.claimPendingBatch(outboxProperties.batchSize, now, leaseUntil)
            .concatMap { event -> publishSingle(event).thenReturn(1) }
            .count()
            .map { it.toInt() }
    }

    fun cleanupSentEvents(): Mono<Long> {
        val cutoff = LocalDateTime.now(clock).minusDays(outboxProperties.retentionDays)
        return outboxEventRepository.deleteSentBefore(cutoff)
            .doOnNext { deleted ->
                if (deleted > 0) {
                    log.info("Cleaned up {} sent outbox event(s) older than {}", deleted, cutoff)
                }
            }
    }

    private fun publishSingle(event: OutboxEvent): Mono<Void> {
        val eventId = event.id!!
        return Mono.fromCallable {
            val payload = objectMapper.readValue(event.payload, ItemEventPayload::class.java)
            ItemEvent.newBuilder()
                .setId(payload.id)
                .setName(payload.name)
                .setType(event.eventType)
                .build()
        }
            .flatMap { avroEvent -> itemProducer.send(event.topic, eventId, avroEvent) }
            .flatMap { outboxEventRepository.markSent(eventId, LocalDateTime.now(clock)) }
            .onErrorResume { ex -> handlePublishError(event, ex) }
    }

    private fun handlePublishError(event: OutboxEvent, ex: Throwable): Mono<Void> {
        val eventId = event.id!!
        val nextAttempts = event.attempts + 1
        val failed = nextAttempts >= outboxProperties.maxAttempts
        val delayMs = outboxProperties.baseBackoffMs * (1L shl (nextAttempts - 1).coerceAtMost(MAX_BACKOFF_SHIFT))
        val nextAttemptAt = LocalDateTime.now(clock).plusNanos(delayMs * NANOS_PER_MILLI)
        val errorMsg = (ex.message ?: ex.javaClass.simpleName).take(MAX_ERROR_LENGTH)

        if (failed) {
            log.error(
                "Outbox event {} for aggregate {} permanently failed after {} attempt(s): {}",
                eventId, event.aggregateId, nextAttempts, errorMsg, ex
            )
        } else {
            log.warn(
                "Outbox event {} for aggregate {} failed on attempt {}/{}; retrying at {}: {}",
                eventId, event.aggregateId, nextAttempts, outboxProperties.maxAttempts, nextAttemptAt, errorMsg
            )
        }

        return outboxEventRepository.markRetryOrFailed(eventId, nextAttempts, nextAttemptAt, errorMsg, failed)
    }

    companion object {
        private const val MAX_BACKOFF_SHIFT = 10
        private const val NANOS_PER_MILLI = 1_000_000L
        private const val MAX_ERROR_LENGTH = 500
    }
}
