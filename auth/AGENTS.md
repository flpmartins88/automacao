# AGENTS.md — `auth`

Guidance for AI agents working in the **`auth`** module (legacy OAuth2/JWT auth server scaffold). See the root [AGENTS.md](../AGENTS.md) for monorepo-wide conventions.

## Status

- **Excluded from the Gradle build** (`// removed projects: auth` in root `settings.gradle.kts`). Do **not** re-enable or modify it without explicit request.
- Currently does not participate in `./gradlew build`.

## Intended Stack (if revived)

- Spring Boot MVC + Spring Security + JPA/JDBC + OpenFeign (Kotlin), H2 runtime.
- Port: `8888`.
- `auth/README.md` notes it was planned for OAuth2 + JWT tokens using Spring Authorization Server (and originally stalled on `password` grant deprecation).
- OAuth2 resource server / authorization server dependencies are commented out in `build.gradle.kts`.

## Structure

- `src/main/kotlin/automacao/auth/AuthApplication.kt` — entrypoint only (unused imports remain).
- `src/main/resources/application.yml` — port `8888`, placeholder `security.oauth2.client` (`client`/`top-secret`), actuator exposes `*`.
- `src/test/kotlin/automacao/auth/AuthApplicationTests.kt` — generated test scaffold.

## Gotchas

1. **Package name uses Portuguese spelling:** `automacao.auth` (most active modules use `automation.*`).
2. **Legacy Spring Boot / OAuth2 notes:** commented-out `spring-security-oauth2-autoconfigure:2.5.2` and `spring-security-oauth2-authorization-server:0.3.1` are incompatible with Spring Boot 3.2.x — do not simply uncomment them if reviving this module.
3. **Hardcoded placeholder secret** (`top-secret`) and `management.endpoints.web.exposure.include: "*"` in `application.yml` — replace before any real deployment.
