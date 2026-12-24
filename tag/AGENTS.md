# AGENTS.md — `tag`

Guidance for AI agents working in the **`tag`** module (blocking tag lifecycle service). See the root [AGENTS.md](../AGENTS.md) for monorepo-wide conventions.

## Stack & Role

- **Blocking stack (intentional):** Kotlin `1.9.23`, Spring Boot `3.2.1` (Web MVC + Spring Data JPA + Validation), Spring Cloud `2023.0.0` (OpenFeign), MySQL.
- **Port:** `8092`.
- **Depends on:** `:commons` (`automation.events.tag.TagEvent`, `Item`, `Status`). Rebuild `:commons` after `.avsc` changes.
- **External client:** `ItemClient` (`@FeignClient(url = "\${services.item}", name = "item-service")`), default `services.item: http://localhost:8091/items`, calling `GET /{id}`. Enabled via `ClientConfig` (`@EnableFeignClients`).
- **Database:** `tag_db` (user/pass `tag`/`tag`). `application.yml` uses `hibernate.ddl-auto: create-drop` with `show-sql: true` and JDBC batching (`batch_size: 1000`).

## Package Structure (`src/main/kotlin/automation/tag/`)

- `TagApplication.kt` — entrypoint.
- `config/` — `ClientConfig` (OpenFeign), `KafkaConfig` (empty placeholder), `SchedulerConfig` (empty placeholder; commented-out Reactor scheduler).
- `domain/` — `Tag` (`@Entity`, embedded `Item` with `item_id`/`item_name`, `tag_group`, timestamps), `TagStatus` / `TagState` state machine, `TagRepository` (`JpaRepository<Tag, Long>`), `TagService`, `Exceptions.kt`.
- `infrastructure/` — `client/ItemClient.kt`, `ItemService.kt`, `TagNotificationProducer.kt`, `TagTestConsumer.kt` (`@Profile("!test")`).
- `rest/` — `TagController`, `TagExchange.kt` (`TagRequest`, `TagProducedRequest`, `TagResponse`, `ItemResponse`), `ExceptionHandler.kt`.

## Tag Lifecycle & State Machine (`domain/Tag.kt`)

- `getStatus()` derives status by non-null timestamp precedence: `CANCELED` → `SHIPPED` → `ANALYZED` → `PRODUCED` → `CREATED`.
- Allowed transitions: `CREATED` → `PRODUCED`/`CANCELED`; `PRODUCED` → `ANALYZED`/`SHIPPED`/`CANCELED`; `ANALYZED` → `SHIPPED`/`CANCELED`; `SHIPPED` → `CANCELED`; `CANCELED` → none. Invalid transitions throw `IllegalStateException`.

## REST API (`/tags`)

Jackson is configured with **`SNAKE_CASE`**, **`non_null`** inclusion, and **`UTC`** timezone.

| Method | Path | Success | Notes |
|--------|------|---------|-------|
| `POST` | `/tags` | `201 Created` | Fetches item via `ItemClient`, persists `number_of_tags` tags, emits one `TagEvent` per tag |
| `GET` | `/tags` | `200 OK` | Returns all tags |
| `GET` | `/tags/{id}` | `200 OK` | Returns single tag or throws `TagNotFoundException` |
| `POST` | `/tags/{id}/produced` | `200 OK` | Marks `PRODUCED` (`data_produced`), saves, emits `TagEvent` |

- `TagResponse` exposes `id`, `item`, `quantity`, `created`, `produced`, `canceled`, `group` (omits `status`, `analyzed`, `shipped`).
- `analyzeTag(id)` is `TODO("Not yet implemented")`; `cancel` and `ship` have no REST endpoints yet.
- `ExceptionHandler` currently handles only `ItemNotFoundException` → `400` (`{ "errors": [{ "code": "validation_error", "message": "Item $id not found" }] }`).

## Kafka

- **Topic:** `events.tag: tag_events` (`application.yml`).
- **Producer (`TagNotificationProducer`):** sends `automation.events.tag.TagEvent` with **null key** via `KafkaTemplate<String, SpecificRecord>`.
- **Consumer (`TagTestConsumer`, `@Profile("!test")`):** listens to hardcoded `"tag_events"`, logs record value, and manually calls `ack.acknowledge()` (`ack-mode: manual`, `group-id: tag-service`).
- **Serializer:** `io.confluent:kafka-avro-serializer:7.3.3` for both key and value, `specific.avro.reader: true`, `schema.registry.url: http://localhost:8081`.

## Commands

```bash
./gradlew :tag:build
./gradlew :tag:test
./gradlew :tag:test --tests "automation.tag.rest.TagControllerTest"
./gradlew :tag:bootRun
./gradlew :tag:docker    # generates tag/build/Dockerfile and builds tag-service image
```

## Testing Conventions

- `TagControllerTest`: `@ActiveProfiles("test")`, `@SpringBootTest(webEnvironment = RANDOM_PORT)`, `@EmbeddedKafka(topics = ["tag_events"], partitions = 1)`, `@DirtiesContext`, `@TestInstance(PER_CLASS)`, `@AutoConfigureMockMvc`.
- Uses H2 (`jdbc:h2:mem:tag_test`, `create-drop`) and `schema.registry.url: mock://testUrl`.
- Mocks `ItemClient` with **Mockito `@MockBean`** (not WireMock).
- Helpers live in `src/test/kotlin/automation/tag/Builders.kt`.
- `TagApplicationTests` is a basic `contextLoads()` smoke test (works without `@EmbeddedKafka` because `TagTestConsumer` is `@Profile("!test")`).

## Gotchas

1. **Bean Validation annotations missing `@field:`:** In `TagExchange.kt`, `@NotNull`/`@Min`/`@Max` sit on Kotlin constructor params rather than fields, and `TagController.markAsProduced` lacks `@Valid`. Also note the field spelling `dataProduced` (`data_produced`), used with `!!` in `TagService.produceTag`.
2. **Unhandled exceptions:** `TagNotFoundException`, `TagAlreadyProducedException`, `RestException`, `IllegalStateException`, and Feign errors (e.g., `404` from `item-service` throws `FeignException.NotFound`) are not handled in `ExceptionHandler.kt`.
3. **Docker / Compose mismatches:**
   - `application-docker.yml` only overrides `spring.datasource.url` — Kafka (`localhost:9092`), Schema Registry (`http://localhost:8081`), and `services.item` (`http://localhost:8091/items`) remain pointed at `localhost`.
   - `docker-compose.yml` sets `build: tag/build/docker`, while `automation.docker` writes `tag/build/Dockerfile`.
   - Legacy `tag/Dockerfile` uses `openjdk:18-alpine` and `COPY build/libs/*.jar` (which matches plain JAR too).
4. **`ddl-auto: create-drop`** is enabled in `application.yml` (drops table on shutdown in non-test runs).
5. **Kafka key & topic quirks:** Producer sends with null key using `KafkaAvroSerializer`; `TagTestConsumer` hardcodes `"tag_events"` instead of `\${events.tag}`.
6. **`Tag.equals`** omits `analyzed` and `shipped`.
