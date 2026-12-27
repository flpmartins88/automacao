package automation.item

import io.r2dbc.spi.ConnectionFactory
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.core.io.ClassPathResource
import org.springframework.r2dbc.connection.init.ConnectionFactoryInitializer
import org.springframework.r2dbc.connection.init.ResourceDatabasePopulator

@TestConfiguration
class InitDatabaseConfig {

    @Bean
    fun initialize(connectionFactory: ConnectionFactory): ConnectionFactoryInitializer {
        val populator = ResourceDatabasePopulator(ClassPathResource("schema.sql"))
        return ConnectionFactoryInitializer().apply {
            setConnectionFactory(connectionFactory)
            setDatabasePopulator(populator)
        }
    }
}
