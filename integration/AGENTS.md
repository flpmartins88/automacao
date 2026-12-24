# AGENTS.md — `integration`

Guidance for AI agents working in the **`integration`** module (empty placeholder for integration tests/helpers). See the root [AGENTS.md](../AGENTS.md) for monorepo-wide conventions.

## Role & Stack

- Plain Kotlin/JVM Gradle module — **not** a Spring Boot service.
- Dependencies: `kotlin("stdlib")` and JUnit 5 (`5.9.0`).
- Currently contains only `build.gradle.kts` (no `src/` directory yet).

## Commands

```bash
./gradlew :integration:build
./gradlew :integration:test
```

## Gotchas

1. **Inherited Gradle setup:** `useJUnitPlatform()` and Java/Kotlin target `21` are inherited from root `build.gradle.kts` via the `java` and `kotlin` plugins.
2. Do not add Spring Boot plugins here unless intentionally converting this module into a service.
