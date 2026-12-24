# AGENTS.md — `analysis`

Guidance for AI agents working in the **`analysis`** module (quality analysis service scaffold). See the root [AGENTS.md](../AGENTS.md) for monorepo-wide conventions.

## Role & Stack

- Spring Boot **blocking** service (Spring Web MVC + Spring Data JPA + Validation + Kafka).
- Written in **Kotlin**.
- Depends on `:commons` and Confluent `kafka-avro-serializer:7.3.3`.
- Includes `spring-boot-starter-actuator`, `spring-boot-devtools`, H2 (test), `spring-kafka-test`, `awaitility:4.0.3`.

## Structure

- `src/main/kotlin/automation/analysis/AnalysisApplication.kt` — Spring Boot entrypoint.
- `src/main/kotlin/automation/analysis/Exam.kt` — early domain model prototype:
  - `Exam(itemId, inspections)` with `createdAt` / `updatedAt` timestamps.
  - `Inspection` abstract base class with `NumericInspection`, `OptionInspection` (`Option`), and `FormulaInspection`.
  - `Analysis(exam, results)`.
- No controllers, repositories, Kafka listeners, `application.yml`, or tests exist yet.

## Commands

```bash
./gradlew :analysis:build
./gradlew :analysis:test
```

## Gotchas

1. **Bug in `NumericInspection.isValid` (`Exam.kt`):** returns `results.isNotEmpty() && results.all { true }`, which ignores the actual comparison results and always returns `true` when any bound is set.
2. **Broken top-level sample in `Exam.kt`:** `itemAnalysis` calls `NumericInspection.isValid("")`, which casts `value as Float` and will throw `ClassCastException` if that file-level property is initialized.
3. **`FormulaInspection.isValid`** is a stub that always returns `false`.
4. **No runtime DB driver or configuration:** `spring-boot-starter-data-jpa` is declared without a MySQL driver or `application.yml` (`h2` is `testImplementation` only), so `bootRun` will fail until configured.
5. **No Docker plugin** applied to this module.
