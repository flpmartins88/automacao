package automation.item.infrastructure.outbox

import automation.events.Type
import automation.item.config.EventProperties
import automation.item.domain.Item
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.stereotype.Component
import reactor.core.publisher.Mono
import java.time.Clock
import java.time.LocalDateTime

@Component
class OutboxWriter(
    private val outboxEventRepository: OutboxEventRepository,
    private val eventProperties: EventProperties,
    private val objectMapper: ObjectMapper,
    private val clock: Clock
) {

    fun enqueue(item: Item, type: Type): Mono<OutboxEvent> {
        val now = LocalDateTime.now(clock)
        val payload = objectMapper.writeValueAsString(
            ItemEventPayload(id = item.id!!, name = item.name)
        )
        val event = OutboxEvent(
            aggregateId = item.id!!,
            eventType = type,
            topic = eventProperties.item,
            payload = payload,
            status = OutboxStatus.PENDING,
            attempts = 0,
            nextAttemptAt = now,
            createdAt = now
        )
        return outboxEventRepository.insert(event)
    }
}
