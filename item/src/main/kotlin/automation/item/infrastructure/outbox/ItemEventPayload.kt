package automation.item.infrastructure.outbox

data class ItemEventPayload(
    val id: Long,
    val name: String
)
