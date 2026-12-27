package automation.item

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.scheduling.annotation.EnableScheduling

@SpringBootApplication
@EnableScheduling
class ItemApplication

fun main(args: Array<String>) {
    runApplication<ItemApplication>(*args)
}
