# AGENTS.md — `item`

Guidance for AI agents working in the **`item`** module (reactive item CRUD service). See the root [AGENTS.md](../AGENTS.md) for monorepo-wide stack, Gradle, and Docker conventions.

## Stack & Role

- **Reactive stack (intentional):** Spring WebFlux + Spring Data R2DBC (MySQL) + Reactor Kotlin extensions. Do **not** introduce blocking MVC, JPA, or `Thread.sleep` in production code.
- **Port:** `8091` (`server.port: ${PORT:8091}`).
- **Depends on:** `:commons` (uses `automation.events.Type` and `automation.events.item.ItemEvent`). Rebuild `:commons` after `.avsc` changes before building `:item`.
- **Database:** `item_db`, table `item(id, code, name, price)`. No Flyway/Liquibase — schema is defined in `data/setup-database.sql` (local/Docker) and `src/test/resources/schema.sql` (tests).

## Package Structure

- `src/main/kotlin/automation/item/ItemApplication.kt` — Spring Boot entrypoint.
- `src/main/java/automation/item/config/EventProperties.java` — `@ConfigurationProperties(prefix = "events")` (`events.item`). **Intentionally written in Java** (see Gotchas).
- `src/main/kotlin/automation/item/config/PropertiesConfig.kt` — enables `EventProperties`.
- `src/main/kotlin/automation/item/domain/` — `Item` entity (`@Id id`, UUID `code`, `name`, `price`), `ItemRepository` (`ReactiveCrudRepository<Item, Long>`), `ItemService`, `ItemNotFoundException`.
- `src/main/kotlin/automation/item/infrastructure/ItemProducer.kt` — publishes `ItemEvent` to Kafka via `KafkaTemplate<Long, ItemEvent>` wrapped with `.toMono()`.
- `src/main/kotlin/automation/item/rest/` — `ItemController`, `ItemRequest`, `ItemResponse`, `ExceptionHandler`.

## REST API (`/items`)

| Method | Path | Success | Notes |
|--------|------|---------|-------|
| `POST` | `/items` | `201 Created` | Saves item, then publishes `ItemEvent(Type.NEW)` |
| `GET` | `/items` | `200 OK` | Returns `Flux<ItemResponse>` |
| `GET` | `/items/{id}` | `200 OK` | `404` if missing |
| `PUT` | `/items/{id}` | `200 OK` | Updates `name` and `price`; does **not** publish a Kafka event |
| `DELETE` | `/items/{id}` | `200 OK` | Returns deleted `ItemResponse`, then publishes `ItemEvent(Type.DELETED)` |

- **Validation (`ItemRequest`):** `name` (`@NotBlank`, length 3–50), `price` (`@NotNull`, min `1`, max `99999999`).
- **Errors (`ExceptionHandler`):** `400`, `404`, and `405` return `{ "errors": [{ "code": "...", "message": "..." }] }`. Uncategorized exceptions return `500` with an empty body.
- **`Item.code`** is generated as a random UUID and persisted, but is not exposed in `ItemResponse` or `ItemEvent`.

## Kafka

- **Topic:** configured by `events.item` (default `item`).
- **Key / Value:** `Long` (`item.id`) / Avro `automation.events.item.ItemEvent` (`KafkaAvroSerializer`).
- **Consumer:** consumer properties exist in `application.yml`, but there is currently no `@KafkaListener` in this module.
- **No transactional outbox:** `ItemService.create` and `ItemService.delete` perform DB persistence followed by Kafka send without a distributed transaction or outbox pattern.

## Commands

```bash
./gradlew :item:build
./gradlew :item:test
./gradlew :item:test --tests "automation.item.ItemControllerTest"
./gradlew :item:bootRun
./gradlew :item:docker    # builds item-service image via automation.docker plugin
```

## Testing Conventions

- Extend `SpringBaseTest` (`@ActiveProfiles("test")`, `@SpringBootTest`, `@AutoConfigureWebTestClient`, `@EmbeddedKafka` on topic `item`, `schema.registry.url: mock://testUrl`).
- Uses in-memory H2 R2DBC (`r2dbc:h2:mem:///test-db` with `MODE=MYSQL`); `InitDatabaseConfig` runs `src/test/resources/schema.sql` on startup.
- `ItemControllerTest` uses `@TestInstance(PER_CLASS)` and `@Order(...)` with a shared embedded Kafka consumer and database — be careful with ordering and leftover events when adding tests (call `getEventFromConsumer()` whenever a test triggers a Kafka event).
- Blocking calls like `.block()` are acceptable in test helpers (`persist`, cleanup), not in main code.

## Gotchas

1. **Keep `EventProperties.java` in Java:** `spring-boot-configuration-processor` is configured without Kapt, so converting it to Kotlin breaks metadata generation (see comment in `PropertiesConfig.kt`).
2. **Stale `item/Dockerfile`:** `item/Dockerfile` uses `FROM openjdk:18-alpine` and copies `build/libs/item.jar`, while `automation.docker` generates its own Dockerfile/image. Use `./gradlew :item:docker` for the compose image.
3. **Port `8091` conflict in root `docker-compose.yml`:** both `item-service` and `kafka-broker` map host port `8091:8091`.
4. **Local vs Docker DB credentials:** `application.yml` uses `root`/`root`, while `application-docker.yml` uses `item`/`item` (provisioned by `data/setup-database.sql`).
5. **`item/bin/`** is IDE build output — do not edit files under it.
6. **R2DBC MySQL driver version:** pinned to `dev.miku:r2dbc-mysql:0.8.2.RELEASE`; avoid bumping without testing compatibility with Spring Boot 3.2.
