package automation.item

import automation.events.item.ItemEvent
import automation.item.domain.Item
import automation.item.domain.ItemRepository
import automation.item.infrastructure.outbox.OutboxEventRepository
import automation.item.infrastructure.outbox.OutboxRelay
import io.confluent.kafka.serializers.KafkaAvroDeserializer
import io.confluent.kafka.serializers.KafkaAvroDeserializerConfig
import org.apache.kafka.clients.consumer.Consumer
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.common.serialization.LongDeserializer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.TestInstance
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.data.r2dbc.AutoConfigureDataR2dbc
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.kafka.core.DefaultKafkaConsumerFactory
import org.springframework.kafka.test.EmbeddedKafkaBroker
import org.springframework.kafka.test.context.EmbeddedKafka
import org.springframework.kafka.test.utils.KafkaTestUtils
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.reactive.server.WebTestClient
import java.time.Duration
import java.util.UUID

const val ITEM_TOPIC = "item"
const val NON_EXISTENT_ITEM_ID = 9_999_999L

@ActiveProfiles("test")
@SpringBootTest
@Import(InitDatabaseConfig::class)
@AutoConfigureWebTestClient
@AutoConfigureDataR2dbc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EmbeddedKafka(
    topics = [ITEM_TOPIC],
    partitions = 1,
    controlledShutdown = false
)
open class SpringBaseTest {

    @Autowired
    protected lateinit var webTestClient: WebTestClient

    @Autowired
    protected lateinit var itemRepository: ItemRepository

    @Autowired
    protected lateinit var outboxEventRepository: OutboxEventRepository

    @Autowired
    protected lateinit var outboxRelay: OutboxRelay

    @Autowired
    private lateinit var embeddedKafkaBroker: EmbeddedKafkaBroker

    private lateinit var consumer: Consumer<Long, ItemEvent>

    @BeforeAll
    fun setUpConsumer() {
        val consumerProps = KafkaTestUtils.consumerProps(
            "test-local-${UUID.randomUUID()}", "false",
            embeddedKafkaBroker
        )
        consumerProps[ConsumerConfig.AUTO_OFFSET_RESET_CONFIG] = "latest"
        consumerProps[KafkaAvroDeserializerConfig.SCHEMA_REGISTRY_URL_CONFIG] = "mock://testUrl"
        consumerProps[KafkaAvroDeserializerConfig.SPECIFIC_AVRO_READER_CONFIG] = "true"
        consumerProps[ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG] = LongDeserializer::class.java
        consumerProps[ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG] = KafkaAvroDeserializer::class.java

        val consumerFactory = DefaultKafkaConsumerFactory<Long, ItemEvent>(consumerProps)
        consumer = consumerFactory.createConsumer()
        embeddedKafkaBroker.consumeFromAnEmbeddedTopic(consumer, ITEM_TOPIC)
        drainConsumer()
    }

    @AfterAll
    fun finish() {
        consumer.close()
    }

    protected fun persist(item: Item): Item =
        itemRepository.save(item).block()!!

    protected fun flushOutbox(): Int =
        outboxRelay.processPendingEvents().block() ?: 0

    protected fun getConsumerRecord(topicName: String = ITEM_TOPIC): ConsumerRecord<Long, ItemEvent> =
        KafkaTestUtils.getSingleRecord(consumer, topicName)

    protected fun getEventFromConsumer(topicName: String = ITEM_TOPIC): ItemEvent =
        getConsumerRecord(topicName).value()

    protected fun drainConsumer() {
        if (consumer.assignment().isEmpty()) {
            consumer.poll(Duration.ofMillis(500))
        }
        val assignment = consumer.assignment()
        if (assignment.isNotEmpty()) {
            consumer.seekToEnd(assignment)
            assignment.forEach { consumer.position(it) }
        }
    }

}
