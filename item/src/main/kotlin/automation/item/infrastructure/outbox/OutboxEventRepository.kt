package automation.item.infrastructure.outbox

import automation.events.Type
import io.r2dbc.spi.Row
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.reactive.TransactionalOperator
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import java.time.LocalDateTime

@Repository
class OutboxEventRepository(
    private val databaseClient: DatabaseClient,
    private val transactionalOperator: TransactionalOperator
) {

    fun insert(event: OutboxEvent): Mono<OutboxEvent> =
        databaseClient.sql(
            """
            INSERT INTO outbox_event (
                aggregate_id, event_type, topic, payload, status, attempts, next_attempt_at, created_at
            ) VALUES (
                :aggregateId, :eventType, :topic, :payload, :status, :attempts, :nextAttemptAt, :createdAt
            )
            """.trimIndent()
        )
            .bind("aggregateId", event.aggregateId)
            .bind("eventType", event.eventType.name)
            .bind("topic", event.topic)
            .bind("payload", event.payload)
            .bind("status", event.status.name)
            .bind("attempts", event.attempts)
            .bind("nextAttemptAt", event.nextAttemptAt)
            .bind("createdAt", event.createdAt)
            .filter { statement -> statement.returnGeneratedValues("id") }
            .map { row, _ -> (row.get("id") as Number).toLong() }
            .one()
            .map { id -> event.copy(id = id) }

    fun requeueExpiredProcessing(now: LocalDateTime): Mono<Long> =
        databaseClient.sql(
            """
            UPDATE outbox_event
            SET status = 'PENDING', locked_until = NULL
            WHERE status = 'PROCESSING' AND locked_until < :now
            """.trimIndent()
        )
            .bind("now", now)
            .fetch()
            .rowsUpdated()

    fun claimPendingBatch(limit: Int, now: LocalDateTime, leaseUntil: LocalDateTime): Flux<OutboxEvent> =
        transactionalOperator.transactional(
            requeueExpiredProcessing(now)
                .thenMany(
                    databaseClient.sql(
                        """
                        SELECT id, aggregate_id, event_type, topic, payload, status, attempts,
                               next_attempt_at, locked_until, last_error, created_at, sent_at
                        FROM outbox_event e
                        WHERE e.status = 'PENDING'
                          AND e.next_attempt_at <= :now
                          AND NOT EXISTS (
                              SELECT 1 FROM outbox_event prev
                              WHERE prev.aggregate_id = e.aggregate_id
                                AND prev.status IN ('PENDING', 'PROCESSING')
                                AND prev.id < e.id
                          )
                        ORDER BY e.id ASC
                        LIMIT :limit
                        FOR UPDATE SKIP LOCKED
                        """.trimIndent()
                    )
                        .bind("now", now)
                        .bind("limit", limit)
                        .map { row, _ -> row.toOutboxEvent() }
                        .all()
                        .concatMap { event ->
                            databaseClient.sql(
                                """
                                UPDATE outbox_event
                                SET status = 'PROCESSING', locked_until = :leaseUntil
                                WHERE id = :id
                                """.trimIndent()
                            )
                                .bind("leaseUntil", leaseUntil)
                                .bind("id", event.id!!)
                                .fetch()
                                .rowsUpdated()
                                .thenReturn(event.copy(status = OutboxStatus.PROCESSING, lockedUntil = leaseUntil))
                        }
                )
        )

    fun markSent(id: Long, sentAt: LocalDateTime): Mono<Void> =
        databaseClient.sql(
            """
            UPDATE outbox_event
            SET status = 'SENT', sent_at = :sentAt, locked_until = NULL, last_error = NULL
            WHERE id = :id
            """.trimIndent()
        )
            .bind("sentAt", sentAt)
            .bind("id", id)
            .fetch()
            .rowsUpdated()
            .then()

    fun markRetryOrFailed(
        id: Long,
        attempts: Int,
        nextAttemptAt: LocalDateTime,
        lastError: String,
        failed: Boolean
    ): Mono<Void> =
        databaseClient.sql(
            """
            UPDATE outbox_event
            SET status = :status,
                attempts = :attempts,
                next_attempt_at = :nextAttemptAt,
                locked_until = NULL,
                last_error = :lastError
            WHERE id = :id
            """.trimIndent()
        )
            .bind("status", if (failed) OutboxStatus.FAILED.name else OutboxStatus.PENDING.name)
            .bind("attempts", attempts)
            .bind("nextAttemptAt", nextAttemptAt)
            .bind("lastError", lastError.take(MAX_ERROR_LENGTH))
            .bind("id", id)
            .fetch()
            .rowsUpdated()
            .then()

    fun deleteSentBefore(cutoff: LocalDateTime): Mono<Long> =
        databaseClient.sql(
            """
            DELETE FROM outbox_event
            WHERE status = 'SENT' AND sent_at < :cutoff
            """.trimIndent()
        )
            .bind("cutoff", cutoff)
            .fetch()
            .rowsUpdated()

    fun findAll(): Flux<OutboxEvent> =
        databaseClient.sql(
            """
            SELECT id, aggregate_id, event_type, topic, payload, status, attempts,
                   next_attempt_at, locked_until, last_error, created_at, sent_at
            FROM outbox_event
            ORDER BY id ASC
            """.trimIndent()
        )
            .map { row, _ -> row.toOutboxEvent() }
            .all()

    fun deleteAll(): Mono<Void> =
        databaseClient.sql("DELETE FROM outbox_event")
            .fetch()
            .rowsUpdated()
            .then()

    private fun Row.toOutboxEvent(): OutboxEvent =
        OutboxEvent(
            id = (get("id") as Number).toLong(),
            aggregateId = (get("aggregate_id") as Number).toLong(),
            eventType = Type.valueOf(get("event_type", String::class.java)!!),
            topic = get("topic", String::class.java)!!,
            payload = get("payload", String::class.java)!!,
            status = OutboxStatus.valueOf(get("status", String::class.java)!!),
            attempts = (get("attempts") as Number).toInt(),
            nextAttemptAt = get("next_attempt_at", LocalDateTime::class.java)!!,
            lockedUntil = get("locked_until", LocalDateTime::class.java),
            lastError = get("last_error", String::class.java),
            createdAt = get("created_at", LocalDateTime::class.java)!!,
            sentAt = get("sent_at", LocalDateTime::class.java)
        )

    companion object {
        private const val MAX_ERROR_LENGTH = 500
    }
}
