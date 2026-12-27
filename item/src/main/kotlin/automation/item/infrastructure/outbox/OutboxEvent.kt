package automation.item.infrastructure.outbox

import automation.events.Type
import java.time.LocalDateTime

data class OutboxEvent(
    val id: Long? = null,
    val aggregateId: Long,
    val eventType: Type,
    val topic: String,
    val payload: String,
    val status: OutboxStatus,
    val attempts: Int = 0,
    val nextAttemptAt: LocalDateTime,
    val lockedUntil: LocalDateTime? = null,
    val lastError: String? = null,
    val createdAt: LocalDateTime,
    val sentAt: LocalDateTime? = null
)
