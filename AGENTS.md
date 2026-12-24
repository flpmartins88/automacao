# AGENTS.md

Guidance for AI agents working in the **automation** monorepo (Gradle multi-module, event-driven microservices around **tag** lifecycle).

## Stack

- **JVM 21** (`.tool-versions`: `openjdk-21`)
- **Kotlin 1.9.23**, **Spring Boot 3.2.1**, **Spring Cloud 2023.0.0**
- **Kafka** + **Confluent Avro** + Schema Registry
- Use the Gradle wrapper: `./gradlew` (Windows: `.\gradlew`)

## Modules (`settings.gradle.kts`)

| Module | Role | Stack / notes |
|--------|------|----------------|
| `commons` | Avro schemas (`src/main/avro/*.avsc`), shared events | Rebuild after `.avsc` changes — downstream services depend on generated Java |
| `item` | Item CRUD, produces `ItemEvent` | **Reactive:** WebFlux + R2DBC (MySQL). Port **8091**. Docker plugin |
| `tag` | Tag lifecycle, calls `item` via Feign | **Blocking:** MVC + JPA (MySQL). Port **8092**. Topic `tag_events`. Docker plugin |
| `inventory` | Stock from Kafka events | MVC + JPA, consumes `item_created` / `item_produced` |
| `order` | Orders (calls `item` via Feign, no Kafka yet) | **Blocking:** MVC + JPA (MySQL), mostly Java. WireMock tests |
| `analysis` | Analysis service | Mostly scaffolded |
| `gateway` | Edge routing | Spring Cloud Gateway |
| `data-stream-processor` | Stream processing | Kafka Streams |
| `integration` | Integration helpers | Plain Kotlin/JUnit — not a Boot service |
| `production` | Listed in Gradle | **No source folder** — remove from `settings.gradle.kts` or add the module before building |

**Not in Gradle build**

- `auth/` — exists on disk but excluded (`// removed projects: auth`). Do not re-enable without explicit request.
- `frontend/` — Flutter 3.x app; not built by Gradle. Compose frontend/proxy stanzas are commented out.

**Mixed stacks are intentional.** Keep `item` reactive; keep blocking modules on JPA/MVC. Do not unify stacks without a clear reason.

## Architecture (short)

Services communicate via **Kafka** (Avro, Schema Registry). Synchronous lookups use **REST/Feign** (e.g. `tag` → `item` at `services.item`).

- `commons`: namespace `automation.events.*` — `ItemEvent`, `ItemProduced`, `TagEvent`, etc.
- `item` → topic `item` on create/delete (`ItemProducer`)
- `tag` → topic `tag_events`
- `inventory` reacts to item creation/production events

**Kafka topics** (compose `kafka-setup` + configs): `item`, `item_created`, `item_produced`, `tag_events`, `order`, `customer`, `payment`, `order_completed`.

## Build, run, test

```bash
./gradlew clean build                    # all modules
./gradlew :item:build                    # single module (:tag, :inventory, :commons, …)
./gradlew :item:test
./gradlew :item:test --tests "automation.item.ItemControllerTest"
./gradlew :item:bootRun                  # needs MySQL + Kafka + Schema Registry
```

**Local infra** (minimal):

```bash
docker-compose up -d mysql kafka-broker schema-registry zookeeper
```

**Docker images** — plugin `automation.docker` only on **`item`** and **`tag`**:

```bash
./gradlew :item:docker    # → item-service:<version> and :latest
./gradlew :tag:docker     # populates tag/build/docker for compose
```

Full stack: `./gradlew clean build` → `docker-compose build` → `docker-compose up`

## Configuration conventions

- Kafka: `KafkaAvroSerializer` / `KafkaAvroDeserializer`, `specific.avro.reader: true`, `schema.registry.url` from properties
- Listener default: `ack-mode: manual`
- **Local:** `application.yml` — `localhost:9092`, `localhost:8081`, `localhost:3306`
- **Docker profile:** `SPRING_PROFILES_ACTIVE=docker` → `application-docker.yml` (`kafka-broker:29092`, `schema-registry:8081`, `mysql:3306`)
- DB schemas/users: `data/setup-database.sql` (`item_db`/`item`, `tag_db`/`tag`, `order_db`/`order`, …)

## Testing

- JUnit 5, `@ActiveProfiles("test")`, `application-test.yml` per module
- **Kafka:** `@EmbeddedKafka`, `schema.registry.url=mock://testUrl` — see `item/.../SpringBaseTest.kt`
- **DB:** `r2dbc-h2` + H2 (`item`) or H2 runtime (blocking modules)
- **tag:** Mockito `@MockBean` for Feign calls to item-service (`ItemClient`)
- **order:** WireMock (`WiremockInitializer`) for Feign calls to item-service (`ItemClient`)

## buildSrc plugins

- `automation.docker` — `dockerfile` → `docker-image` → `docker-tag` → `docker`; base image `amazoncorretto:22-alpine`; JAR at `/automation/app.jar` (`bootJar` has no version suffix in archive name)
- `spring.kafka` — registered, **not applied** by any module

## Code and docs conventions

- README and some comments in **Brazilian Portuguese**; identifiers often English
- Minimize change scope; match existing patterns in the module you edit
- Do not add trivial tests or comments unless they explain non-obvious behavior

## Gotchas

1. **`production`** in `settings.gradle.kts` without a directory can break the root build.
2. **Schema Registry** in `docker-compose.yml` may be misconfigured for plain local Kafka (`KAFKASTORE_SECURITY_PROTOCOL: SASL_SSL`, HTTPS listener) while services use `http://localhost:8081` — registry container may fail to start.
3. **`item-service`** in compose uses `image: item-service` without `build:` — image must exist locally (`./gradlew :item:docker` first).
4. After changing Avro in `commons`, run `./gradlew :commons:build` before building consumers.
