package automation.item.infrastructure

import automation.events.item.ItemEvent
import org.apache.kafka.clients.producer.ProducerRecord
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.support.SendResult
import org.springframework.stereotype.Component
import reactor.core.publisher.Mono
import reactor.kotlin.core.publisher.toMono
import java.nio.charset.StandardCharsets

@Component
class ItemProducer(
    private val kafkaTemplate: KafkaTemplate<Long, ItemEvent>
) {

    fun send(topic: String, eventId: Long, event: ItemEvent): Mono<SendResult<Long, ItemEvent>> {
        val record = ProducerRecord(topic, event.id, event).apply {
            headers().add(EVENT_ID_HEADER, eventId.toString().toByteArray(StandardCharsets.UTF_8))
        }
        return kafkaTemplate.send(record).toMono()
    }

    companion object {
        const val EVENT_ID_HEADER = "event-id"
    }
}
