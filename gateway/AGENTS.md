# AGENTS.md — `gateway`

Guidance for AI agents working in the **`gateway`** module (Spring Cloud Gateway edge router). See the root [AGENTS.md](../AGENTS.md) for monorepo-wide conventions.

## Role & Stack

- Spring Boot + **Spring Cloud Gateway** (reactive Netty stack — do not add `spring-boot-starter-web`).
- Written in **Java** (`GatewayApplication.java` and `RouteConfig`), though Kotlin JVM/Spring plugins are also enabled in `build.gradle.kts`.
- Includes `spring-boot-starter-actuator`.
- Does **not** depend on `:commons` or Kafka.

## Structure & Routing

- `src/main/java/automacao/gateway/GatewayApplication.java` — contains both `GatewayApplication` and package-private `RouteConfig`:
  - `/tags` → `http://localhost:8092` (`tagRoutes`)
  - `/items/**` → `http://localhost:8091` (`itemRoutes`)
- `src/main/resources/application.yml` — currently all commented out (CORS placeholder). Default server port is Spring Boot's `8080`.
- `src/test/java/automacao/gateway/GatewayApplicationTests.java` — basic context test.

## Commands

```bash
./gradlew :gateway:build
./gradlew :gateway:test
./gradlew :gateway:bootRun
```

## Gotchas

1. **Package name uses Portuguese spelling:** `automacao.gateway` (most other modules use `automation.*`). Keep consistency within this module unless explicitly renaming.
2. **Tag route path does not match subpaths:** `tagRoutes` matches `.path("/tags")` instead of `.path("/tags/**")`, so endpoints like `/tags/{id}` are not routed.
3. **Hardcoded `localhost` targets:** route URIs point to `http://localhost:8091` and `http://localhost:8092` (no Docker profile or property externalization yet).
4. **No Docker plugin:** `automation.docker` is not applied to this module.
5. **Commented-out Sleuth:** `build.gradle.kts` has a `FIXME` note to migrate from Sleuth to Micrometer.
