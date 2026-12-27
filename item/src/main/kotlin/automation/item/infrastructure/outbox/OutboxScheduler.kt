package automation.item.infrastructure.outbox

import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.util.concurrent.atomic.AtomicBoolean

@Component
@ConditionalOnProperty(prefix = "outbox", name = ["enabled"], havingValue = "true", matchIfMissing = true)
class OutboxScheduler(
    private val outboxRelay: OutboxRelay
) {

    private val log = LoggerFactory.getLogger(OutboxScheduler::class.java)
    private val polling = AtomicBoolean(false)

    @Scheduled(fixedDelayString = "\${outbox.poll-interval-ms:1000}")
    fun poll() {
        if (!polling.compareAndSet(false, true)) {
            return
        }
        outboxRelay.processPendingEvents()
            .doOnError { ex -> log.error("Error while polling outbox events", ex) }
            .doFinally { polling.set(false) }
            .subscribe()
    }

    @Scheduled(cron = "\${outbox.cleanup-cron:0 0 3 * * *}")
    fun cleanup() {
        outboxRelay.cleanupSentEvents()
            .doOnError { ex -> log.error("Error while cleaning up sent outbox events", ex) }
            .subscribe()
    }
}
