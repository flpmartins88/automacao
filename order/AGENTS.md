# AGENTS.md — `order`

Guidance for AI agents working in the **`order`** module (blocking order creation/lookup service). See the root [AGENTS.md](../AGENTS.md) for monorepo-wide conventions.

## Stack & Role

- **Blocking stack (intentional):** Spring Boot `3.2.1` (Web MVC + Spring Data JPA + Validation) + Spring Cloud OpenFeign (`2023.0.0`), MySQL.
- **Languages:** predominantly **Java** (Java 21). Only `src/main/kotlin/automation/order/OrderApplication.kt` (`@EnableFeignClients`) is Kotlin; all other source and test files are Java.
- **Port:** no `src/main/resources/application.yml` exists — defaults to `8080`.
- **Database:** `data/setup-database.sql` provisions `order_db` (user/pass `order`/`order`).
- **External client:** `ItemClient` (`@FeignClient(name = "item", url = "${application.clients.item}")`), calling `GET /items/{item}`.
- **Kafka:** **not wired up yet** (`:commons` is declared in `build.gradle.kts` but unused; no Kafka dependencies, producers, or consumers).

## Package Structure (`automation.order.*`)

- `OrderApplication.kt` (`src/main/kotlin/`) — entrypoint with `@EnableFeignClients`.
- `commons/` — `ApiException` (checked exception with `errorCode` and `HttpStatus`).
- `domain/` — `Order` (`@Table(name = "orders")`, unique index `order_code_idx` on UUID `code`, `@ElementCollection List<Item>`), `Item` (`@Embeddable`: `id`, `name`, `quantity`, `price` in cents), `OrderRepository` (`findByCode`), `OrderService`, `OrderNotFoundException`, `ItemNotFoundException`.
- `dto/` — `OrderDto`, `ItemDto` (Java records).
- `infrastructure/web/` — `OrderController`, `OrderRequest`, `ItemRequest`, `OrderResponse`, `ItemResponse`, `ApplicationExceptionHandler`.
- `infrastructure/web/clients/item/` — `ItemClient`, client `ItemResponse(id, name, price)`.

## REST API (`/orders`)

| Method | Path | Success | Notes |
|--------|------|---------|-------|
| `POST` | `/orders` | `201 Created` | Validates items via `ItemClient` (per-request `HashMap` cache), persists `Order`, returns `OrderResponse` |
| `GET` | `/orders/{code}` | `200 OK` | Looks up order by UUID `code`, or `404` |

- **Errors (`ApplicationExceptionHandler`):** JSON array using `error_code` (`404 ORDER_NOT_FOUND`, `400 ITEM_NOT_FOUND`, `400 invalid_request_body`, `400 invalid_value` with `field`/`message`, or `ApiException` status). Fallback `500` returns a plain `String` (`exception.getMessage()`).

## Commands

```bash
./gradlew :order:build
./gradlew :order:test
./gradlew :order:test --tests "automation.order.infrastructure.web.OrderControllerTest"
```

## Testing Conventions

- Extend `SpringBaseTest` (`@SpringBootTest`, `@ActiveProfiles("test")`, `@ContextConfiguration(initializers = WiremockInitializer.class)`, `@AutoConfigureMockMvc`).
- `WiremockInitializer` starts a dynamic-port `WireMockServer` and injects `wiremock_url` for `application.clients.item` (`src/test/resources/application-test.yml`).
- Uses H2 auto-configured by Spring Boot for tests (`testRuntimeOnly("com.h2database:h2")`).
- `OrderControllerTest` covers `GET /orders/{code}` (200/404) and `POST /orders` (201, missing item 400, null `customerId` 400).

## Gotchas

1. **Missing `src/main/resources/application.yml`:** cannot boot outside `test` profile unless `application.clients.item` and `spring.datasource.*` are provided externally.
2. **ID type mismatch with `item` service:** `order` models item IDs as `String` (UUIDs in tests), whereas `item` uses `Long` IDs on `/items/{id}`.
3. **`customerId` is silently discarded:** `OrderRequest` requires `@NotNull customerId`, but `OrderService.create`, `Order`, and `OrderResponse` never persist or return it.
4. **Incomplete validation:** `OrderRequest.items` lacks `@Valid` and `ItemRequest` has no constraints on `id` or `quantity` (calling `Item.getTotal()` with `null` quantity throws NPE).
5. **Broken `order/Dockerfile`:** uses `openjdk:18-alpine` (project targets Java 21) and `COPY build/libs/*.jar /automation/app.jar` (ambiguous when plain JAR is also emitted). Not wired to `automation.docker` or `docker-compose.yml`.
6. **Lazy `@ElementCollection` relies on OSIV:** `OrderController.get()` accesses `order.getItems()` outside the service layer via Spring Boot's default `open-in-view=true`.
7. **Test isolation:** `OrderControllerTest` does not clear `OrderRepository` or reset `WireMockServer` between tests.
8. **Unused dependencies/code:** `:commons`, `jackson-module-kotlin`, `reactor-kotlin-extensions`, and `Item.getTotal()` are currently unused.
