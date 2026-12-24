# AGENTS.md — `data-stream-processor`

Guidance for AI agents working in the **`data-stream-processor`** module (Kafka Streams scaffold). See the root [AGENTS.md](../AGENTS.md) for monorepo-wide conventions.

## Role & Stack

- Spring Boot + **Kafka Streams** (`org.apache.kafka:kafka-streams`, `spring-kafka`).
- Written in **Java** (`Application.java`), with Kotlin JVM/Spring plugins enabled in `build.gradle.kts`.
- Port: `8095`.
- Depends on `:commons` and Confluent `kafka-avro-serializer:7.3.3`.
- Includes `spring-boot-starter-actuator` and `spring-boot-devtools`.

## Structure

- `src/main/java/automation/data/stream/processor/Application.java` — entrypoint plus package-private `StreamConfig` defining a placeholder `Consumer<KStream<String, String>> process()` bean that logs key/value to stdout.
- `src/main/resources/application.yml` — configures `server.port: 8095` and `spring.kafka.streams.bootstrap-servers: localhost:9091`.
- No tests exist yet (dependencies include `spring-kafka-test` and `awaitility:4.0.3`).

## Commands

```bash
./gradlew :data-stream-processor:build
./gradlew :data-stream-processor:bootRun
```

## Gotchas

1. **Scaffold state:** `StreamConfig.process()` defines a Spring Cloud Stream-style functional `Consumer<KStream<String, String>>` bean, but `spring-cloud-stream` is **not** in `build.gradle.kts` and no `@EnableKafkaStreams` / `StreamsBuilder` topology is wired up yet.
2. **Broker port mismatch:** `application.yml` points to `localhost:9091`, while other modules use `localhost:9092` (in root `docker-compose.yml`, `PLAINTEXT_HOST` is `localhost:9092`).
3. **Missing Avro/Schema Registry config:** `schema.registry.url` and Avro SerDes are not configured in `application.yml` yet, despite depending on `:commons` and `kafka-avro-serializer`.
4. **Avro serializer version differs from `item`:** uses `7.3.3` (vs. `7.2.1` in `item`).
5. **No Docker plugin** applied to this module.
