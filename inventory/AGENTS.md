# AGENTS.md — `inventory`

Guidance for AI agents working in the **`inventory`** module (blocking event-driven stock service). See the root [AGENTS.md](../AGENTS.md) for monorepo-wide conventions.

## Stack & Role

- **Blocking stack (intentional):** Spring Boot `3.2.1` (Web MVC + Spring Data JPA + Validation + Actuator) + Spring Kafka.
- **Language:** 100% **Java** (Java 21), even though `build.gradle.kts` enables Kotlin plugins and stdlib dependencies.
- **Port:** not configured in `application.yml` (defaults to `8080`).
- **Depends on:** `:commons` (`automation.events.item.ItemEvent`, `ItemProducedEvent`, `automation.events.Type`) and Confluent `kafka-avro-serializer:7.3.3`.

## Package Structure (`src/main/java/automation/inventory/`)

- `Application.java` — Spring Boot entrypoint.
- `domain/` — `InventoryService` (`@Service`), checked exceptions (`ItemAlreadyExists`, `ItemNotFoundException`, `MovementAlreadyProcessed`).
- `domain/balance/` — `Balance` (`@Entity`, `@Id item`, `quantity`, `@Version version`), `BalanceRepository` (`@Lock(OPTIMISTIC) findByItem`).
- `domain/movement/` — `Movement` (`@Entity`, unique constraint `unique_production` on `production_id`, `item`, `date`, `type`, `quantity`, `productionDate`), `MovementRepository` (`existsByProductionId`).
- `infrastructure/` — `ItemCreatedConsumer`, `ItemProducedConsumer`.
- `rest/` — `InventoryController`, `InventoryExceptionHandler`, `ItemBalance`.

## Domain & Idempotency (`InventoryService`)

- **`addNewItem(itemId)`** (`@Transactional`): skips with `ItemAlreadyExists` if `balanceRepository.existsById(itemId)`; otherwise creates `Balance(itemId, 0)`.
- **`save(productionId, itemId, operationType, quantity, productionDate)`** (`@Transactional`):
  1. Checks `movementRepository.existsByProductionId(productionId)` → throws `MovementAlreadyProcessed` (enforced in DB via unique constraint `unique_production`).
  2. Loads `Balance` with optimistic lock → throws `ItemNotFoundException`.
  3. Applies `IN` (`add`) or `OUT` (`remove`) and persists `Movement`.

## REST API

- `GET /items/{item}` → `200 OK` returning `ItemBalance(item, quantity)`, or `404` if missing.
- `POST /` → unimplemented `TODO` stub returning `"OK"`.
- **Errors (`InventoryExceptionHandler`):** JSON array `[{ "code": "...", "description": "..." }]` (`404 NOT_FOUND` for `ItemNotFoundException`; `500 UNKNOWN_ERROR` for unhandled `Exception`).

## Kafka Consumers (`application.yml`)

- `group-id: stock-consumer`, `enable-auto-commit: false`, `ack-mode: manual`, `specific.avro.reader: true`.
- Deserializers: `KafkaAvroDeserializer` for both key and value.
- **`ItemCreatedConsumer`** (`${kafka.topics.item_created}`, default `item_created`, `@Transactional`): creates zero-balance entry on `Type.NEW`; acks on success or `ItemAlreadyExists`; `nack(1s)` on other exceptions.
- **`ItemProducedConsumer`** (`${kafka.topics.item_produced}`, default `item_produced`): records `IN` movement using `productionId` (UUID) and `eventDate` (UTC); acks on success or `MovementAlreadyProcessed`; `nack(1s)` on `ItemNotFoundException` (retries if production arrives before item creation).

## Commands

```bash
./gradlew :inventory:build
./gradlew :inventory:test
./gradlew :inventory:test --tests "automation.inventory.rest.InventoryControllerTest"
```

## Testing Conventions

- Extend `BaseSpringTest` (`@ActiveProfiles("test")`, `@SpringBootTest(RANDOM_PORT)`, `@EmbeddedKafka` on `item_created` and `item_produced`, `@TestInstance(PER_CLASS)`, `@AutoConfigureTestDatabase`, `@AutoConfigureMockMvc`).
- Uses H2 in-memory (`jdbc:h2:mem:test`) and `schema.registry.url: mock://testUrl`.
- `@DirtiesContext` is intentionally commented out — restarting the context breaks `EmbeddedKafka` across test classes.
- Use `Awaitility` for asserting asynchronous Kafka consumer side effects (`ItemCreatedConsumerTest`, `ItemProducedConsumerTest`).

## Gotchas

1. **Not runnable outside tests as-is (DB):** no `spring.datasource.*` in `application.yml`, no `application-docker.yml`, no MySQL driver in `build.gradle.kts` (`h2` is `testImplementation` only), and no `inventory_db` in `data/setup-database.sql`.
2. **`schema.registry.url` misconfigured:** `application.yml` points to `http://localhost:8080` (colliding with the service's default port) instead of `8081`.
3. **Topic mismatch with `item` / compose:** subscribes to `item_created`, while `item` publishes to `item` and `docker-compose.yml` creates `item` (not `item_created`).
4. **Broken `inventory/Dockerfile`:** uses `openjdk:18-alpine` (project targets Java 21) and `COPY build/libs/*.jar /automation/app.jar` (fails when both `inventory.jar` and `inventory-1.0.0-plain.jar` exist). Not wired to `automation.docker` or `docker-compose.yml`.
5. **Kafka key type mismatch:** consumers declare `ConsumerRecord<String, ...>`, while `BaseSpringTest` sends `Long` keys serialized with `KafkaAvroSerializer`.
6. **`Movement.type` uses ordinal mapping:** missing `@Enumerated(EnumType.STRING)`.
7. **Optimistic lock errors not nacked:** `ItemProducedConsumer` does not catch `OptimisticLockingFailureException` for manual `nack`.
8. **`Balance.remove`** does not guard against negative stock.
