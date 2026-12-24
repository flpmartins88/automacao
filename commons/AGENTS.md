# AGENTS.md — `commons`

Guidance for AI agents working in the **`commons`** module (shared Avro event schemas and Kotlin helpers). See the root [AGENTS.md](../AGENTS.md) for monorepo-wide conventions.

## Role & Stack

- Plain JVM/Kotlin library (**not** a Spring Boot service).
- Generates Java classes from Avro schemas using `com.github.davidmc24.gradle.plugin.avro` (`1.8.0`) and `org.apache.avro:avro:1.11.1+`.
- **Downstream contract:** `item`, `tag`, `inventory`, `order`, `data-stream-processor`, and `analysis` depend on `:commons`. Always rebuild `:commons` after editing any `.avsc` file before building consumers.

## Avro Schemas (`src/main/avro/`)

| Schema file | Generated FQCN | Kind | Fields / symbols |
|-------------|----------------|------|------------------|
| `Type.avsc` | `automation.events.Type` | enum | `NEW`, `UPDATED`, `DELETED` |
| `Status.avsc` | `automation.events.tag.Status` | enum | `CREATED`, `PRODUCED`, `ANALYZED`, `SHIPPED`, `CANCELED` |
| `Item.avsc` | `automation.events.tag.Item` | record | `id: long`, `name: string` |
| `ItemEvent.avsc` | `automation.events.item.ItemEvent` | record | `id: long`, `name: string`, `type: automation.events.Type` |
| `ItemProduced.avsc` | `automation.events.item.ItemProducedEvent` | record | `productionId: string (uuid)`, `itemId: long`, `quantity: int`, `eventDate: long (timestamp-millis)` |
| `TagEvent.avsc` | `automation.events.tag.TagEvent` | record | `id: long`, `item: tag.Item`, `status: tag.Status`, `quantity: int`, `group: ["null", "string"]`, `created: timestamp-millis`, `produced/analyzed/shipped/canceled: nullable timestamp-millis` |

### Avro Codegen Settings (`build.gradle.kts`)

- `isCreateOptionalGetters = false`
- `isCreateSetters = false` (use builders, e.g., `ItemEvent.newBuilder()...build()`)
- `fieldVisibility = "PRIVATE"`
- Generated sources live in `build/generated-main-avro-java` (registered in `sourceSets.main.java`).

## Kotlin Sources (`src/main/kotlin/`)

- `automation/Tag.kt` — empty placeholder file (package declaration only).
- `generators/Generator.kt` — reflection-based random object generator (`inline fun <reified T : Any> generate(...)`) for tests/prototyping. Supports primitives (`Int`, `Long`, `Double`, `Float`, `Char`, `String`), `Any`, `List`/`Collection`, `Map`, and generic classes. Tested by `src/test/kotlin/generators/GeneratorTest.kt`.

## Commands

```bash
./gradlew :commons:build   # regenerates Avro Java classes, compiles, runs JUnit 5 tests
./gradlew :commons:test
```

## Gotchas

1. **Filename vs. record name mismatch:** `ItemProduced.avsc` generates `ItemProducedEvent`, not `ItemProduced`.
2. **Schema evolution:** Keep Avro backward/forward compatibility in mind when changing fields in `src/main/avro/*.avsc` (consumers use `specific.avro.reader: true` with Schema Registry).
3. **`instrumentedJars` configuration:** `build.gradle.kts` exposes an `instrumentedJars` consumable configuration; do not remove it without checking Gradle resolution across subprojects.
4. **Immutable generated records:** Because `isCreateSetters` is `false`, consumers must construct events via `.newBuilder()`.
