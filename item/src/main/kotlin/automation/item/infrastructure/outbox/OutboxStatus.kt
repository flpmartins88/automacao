package automation.item.infrastructure.outbox

enum class OutboxStatus {
    PENDING,
    PROCESSING,
    SENT,
    FAILED
}
