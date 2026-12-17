# Phases

Built from the user stories in [`Docs/user-stories.md`](Docs/user-stories.md). One phase at a time. Each phase ends
with its explanation in `Docs/explained/phase-N-*.md` and a go-ahead before the next starts.
Every phase adds only the dependencies it needs.

| Phase | User story | Status |
|-------|-----------|--------|
| 0 | Project setup: folders, environment, design docs | ✅ Done |
| 1 | US 1.1 Decompose into four services, database per service | ✅ Done |
| 2 | US 1.2 Inter-service REST with OpenFeign | ✅ Done |
| 3 | US 2.1 + 2.2 Docker: Dockerfiles, compose, docker profile | ✅ Done |
| 4 | US 3.1 Eureka service discovery | ✅ Done |
| 5 | US 3.2 API Gateway: routing, JWT filter, rate limiting | ✅ Done |
| 6 | US 4.1 RabbitMQ events + dead letter queues | ✅ Done |
| 7 | US 4.2 Resilience4j circuit breakers + fallbacks | ✅ Done |
| 8 | US 5.1 Postman end-to-end collection | ✅ Done |
| 9 | US 5.2 Documentation: API contracts, migration log, README | ✅ Done |

---

## Phase 0: Project setup ✅
- Six Spring Boot 3.5.6 / Java 21 projects, each with its own `pom.xml`, Maven wrapper, main class, `application.yml`
  and `.dockerignore`: `customer-service` (8081), `restaurant-service` (8082), `order-service` (8083),
  `delivery-service` (8084), `eureka-server` (8761), `api-gateway` (8080, WebFlux).
- Spring Cloud `2025.0.0` BOM imported in every pom, so later phases add cloud starters without versions.
- `.env.example` / `.env` (gitignored), `docker-compose.yml` with PostgreSQL, and `infra/postgres/init-databases.sql`
  creating `customer_db`, `restaurant_db`, `order_db`, `delivery_db`.
- `Docs/`: user stories, system design, 5 diagrams (SVG + PNG).
- Checked: all six build with `mvnw verify`, the four databases exist, customer-service starts and reports `UP`.

## Phase 1: US 1.1 Decompose the monolith ✅
- JPA, PostgreSQL, Validation, Security, jjwt and springdoc added to the four domain services.
- Each domain ported into its own service, with its own model, repository, service, controller, DTOs, exceptions
  and security. No shared library: the only contracts between services are JSON and the JWT.
  - customer-service: `Customer`, register/login/me/profile, issues the JWT (now also carries `name`),
    `GET /internal/customers/drivers[/{id}]` for delivery-service.
  - restaurant-service: `Restaurant` with `ownerId` + `ownerName` (from the token) instead of `@ManyToOne Customer`.
  - order-service: `Order` with `customerId`, `restaurantId`, `restaurantOwnerId` and a delivery snapshot;
    `OrderItem` with `menuItemId` + name/price snapshot. `PUT /internal/orders/{id}/delivery` for delivery-service.
  - delivery-service: `Delivery` with `orderId`, `driverId`, `customerId`, `restaurantOwnerId` + display copies.
    `POST /internal/deliveries` and `POST /internal/deliveries/order/{id}/cancel` for order-service.
- Each service connects only to its own database. Only in-database FKs remain (`menu_items → restaurants`,
  `order_items → orders`).
- Every service validates the JWT itself (shared secret). From Phase 5 the gateway also checks it first.
- Calls between services: small client classes using Spring's `RestClient`, forwarding the caller's token, with
  downstream 404/400 mapped to the same status. Phase 2 swaps the classes for OpenFeign without touching the services.
- Seed data: customer-service (7 accounts) and restaurant-service (3 restaurants, owners 4 and 5).
- Checked: 20 tests (MockMvc + H2, other services mocked). Live run of all four on PostgreSQL: full flow
  register → order → delivery assigned → picked up → delivered, plus cancel; restaurants still served with
  customer-service stopped. Order placement: 1.3 to 2.4 s (sync delivery + notifications), the baseline for Phase 6.

## Phase 2: US 1.2 OpenFeign between services ✅
- `spring-cloud-starter-openfeign` + `@EnableFeignClients` in order-service and delivery-service.
- The five client classes became `@FeignClient` interfaces with the same names and methods, so the services did not
  change. `RestClientConfig` was deleted.
  - order-service → customer-service (customer exists, saved address), → restaurant-service (active, menu items,
    current prices), → delivery-service (create / cancel delivery).
  - delivery-service → customer-service (drivers), → order-service (order details when an admin assigns a driver,
    delivery progress).
- `FeignConfig` (one per service): `RequestInterceptor` forwards the caller's token; `ErrorDecoder` maps
  400/409 → 400, 401/403 → 403, 404 → 404 (keeping the other service's message), 5xx → 503.
- Service down or slow: Feign's `RetryableException` → `503 "<service> is unavailable, please try again later"`.
  Timeouts: connect 2 s, read 5 s.
- URLs from config (`app.services.*-url`) for now; Phase 4 switches them to Eureka names.
- Checked: 23 tests (+ error decoder unit test, + real Feign call to a stopped service → 503). Live: full flow,
  downstream 404 message kept, restaurant-service / delivery-service / order-service stopped → 503 in < 0.3 s,
  and a failed call rolls back the local change.

## Phase 3: US 2.1 + 2.2 Docker ✅
- Multi-stage `Dockerfile` in all six folders: `eclipse-temurin:21-jdk-alpine` builds with the Maven wrapper
  (dependency layer cached on `pom.xml`), `eclipse-temurin:21-jre-alpine` runs the jar as the non-root user `app`.
- `application-docker.yml` in the four domain services: database host `postgres`, Feign URLs use compose
  service names. Credentials and the JWT secret come from environment variables (`.env`).
- `docker-compose.yml`: postgres + the four services, shared settings through a YAML anchor,
  `depends_on: condition: service_healthy`, `wget` healthchecks on `/actuator/health`, `restart: unless-stopped`.
- `mvnw` converted to LF; `.gitattributes` keeps it that way.
- Checked: 4 images built, all containers healthy, runs as `app`, `docker` profile active, fresh volume
  re-creates the databases, full order flow through the containers.

## Phase 4: US 3.1 Eureka ✅
- eureka-server: `spring-cloud-starter-netflix-eureka-server`, `@EnableEurekaServer`, dashboard on 8761,
  self-preservation off (a stopped service leaves the registry).
- Four services: `spring-cloud-starter-netflix-eureka-client`, `prefer-ip-address: true`, registry at
  `${EUREKA_URL:http://localhost:8761/eureka}` (`http://eureka-server:8761/eureka` in Docker), off in tests.
- Feign clients: `@FeignClient(name = "restaurant-service")` with no URL; the load balancer picks an instance
  from Eureka. All `app.services.*-url` settings deleted.
- Compose: `eureka-server` container with healthcheck; every service waits for it.
- Checked: 23 tests (the service-down test now uses the simple discovery list), 6 containers healthy, the 4
  services registered by IP, full flow by service name, stopped restaurant-service → 503 in 0.02 s.

## Phase 5: US 3.2 API Gateway ✅
- api-gateway: `spring-cloud-starter-gateway-server-webflux`, eureka-client, reactive Redis, jjwt.
- Routes `lb://customer-service`, `lb://restaurant-service`, `lb://order-service`, `lb://delivery-service` for
  `/api/customers/**`, `/api/restaurants/**`, `/api/orders/**`, `/api/deliveries/**`. `/internal/**` is not routed (404).
- `JwtAuthenticationFilter` (global, order -1): register, login, `GET /api/restaurants/**` and health are public;
  everything else needs a valid token, otherwise `401` with the usual error JSON before any service is called.
- Rate limit on `POST /api/orders`: `RequestRateLimiter` + `RedisRateLimiter` (burst 5, refill 1/s) keyed by the
  user id from the token → `429`. Redis container added.
- Decision: services keep validating the token too (their ports are published, and Feign forwards the token), so no
  `X-User-*` headers are needed.
- Checked: 5 gateway tests (401 / 401 / passes / public / internal 404), 8 containers healthy, full flow through
  :8080, 8 simultaneous orders by one user → 5 × 201 + 3 × 429.

## Phase 6: US 4.1 RabbitMQ ✅
- `spring-boot-starter-amqp` in order-service and delivery-service; `rabbitmq:4-management-alpine` in compose
  (UI on 15672, user from `.env`).
- Topic exchange `food-delivery.events`; queues `delivery.order-placed`, `delivery.order-cancelled`,
  `order.delivery-status-updated`, each with a `.dlq` through the direct exchange `food-delivery.dlx`. JSON messages.
- order-service publishes `OrderPlacedEvent` / `OrderCancelledEvent` with `@TransactionalEventListener` (after
  commit). The synchronous delivery calls, `DeliveryClient` and both `/internal` delivery endpoints are gone.
- delivery-service consumes them (idempotent by `orderId`) and publishes `DeliveryStatusUpdatedEvent` on create,
  assign, pickup and delivery; order-service consumes it → `OUT_FOR_DELIVERY` / `DELIVERED`.
- Listener retry: 3 attempts (1 s, 2 s), then reject without requeue → DLQ.
- Notifications run in the background (`@EnableAsync` + `@Async`).
- customer-service `/internal/**` needs no token (listeners have none). The four service ports are no longer
  published: the gateway is the only way in.
- Checked: customer 5, order 10, delivery 6 tests. Live: full flow through the gateway; placement 33–38 ms (was
  1.3–2.4 s); unknown-order event → 3 attempts → DLQ; delivery-service stopped → order still 201, event consumed
  after restart.

## Phase 7: US 4.2 Resilience4j ✅
- `spring-cloud-starter-circuitbreaker-resilience4j` in order/delivery, `spring.cloud.openfeign.circuitbreaker.enabled`,
  same-thread calls (`disable-thread-pool`) so the token is still forwarded.
- One circuit per called service (`CircuitBreakerNameResolver`): 10-call window, min 5 calls, 50% threshold, 10 s open,
  3 half-open calls; 404/400/403 ignored (the service answered).
- A `FallbackFactory` per Feign client: business errors pass through, anything else → 503 with a clear message. The
  driver-list fallback returns an empty list, so the delivery is created as PENDING instead of failing.
- Gateway: reactive `CircuitBreaker` filter on every route → `FallbackController` 503 JSON (was a bare 500); connect 2 s,
  response 8 s, time limiter 10 s.
- `/actuator/circuitbreakers` and `/actuator/circuitbreakerevents` in order/delivery (inside Docker) and
  `/actuator/circuitbreakers` on the gateway.
- Checked: order 11, delivery 9, gateway 5 tests. Live: restaurant-service stopped → 503, circuit OPEN, then 0.03 s
  answers; restarted → HALF_OPEN → CLOSED; delivery-service stopped → orders still 201 in 0.06 s and the gateway answers
  503 JSON; customer-service stopped → delivery created PENDING by the fallback.

## Phase 8: US 5.1 Postman ✅
- `postman/food-delivery.postman_collection.json` (60 requests) + `postman/food-delivery-local.postman_environment.json`,
  everything through `http://localhost:8080`.
- Folders: 1 Auth, 2 Full order flow (with the event-driven delivery check), 3 Customers, 4 Restaurants, 5 Orders
  (cancel → delivery cancelled by event), 6 Deliveries, 7 Gateway (401, 404 internal, 429), 8 Fault tolerance (manual).
- Test scripts save tokens and ids, wait for events, skip the admin assignment when a driver was found, and use
  invalid orders to spend the rate limit without saving anything.
- Checked: valid JSON, every request has tests, every variable defined, every body valid; the expected statuses and
  messages checked live with curl. Still to do: a full Newman run of folders 1–7.

## Phase 9: US 5.2 Documentation ✅
- `Docs/api-contracts.md`: common rules (token, roles, error JSON, status codes), every endpoint per service with
  bodies and example responses, order and delivery status flows, the three events, operations URLs.
- `Docs/migration-decision-log.md`: 15 decisions (boundaries, data, communication, infrastructure) with context, reason
  and cost, plus known limits and next steps.
- `Docs/system-design.md` and diagrams 02, 04, 05 brought in line with what was built (Redis, gateway circuit
  breakers, token checked by gateway and services, only the gateway public).
- `README.md` rewritten: one-command start, URLs, demo accounts, first order with curl, Postman, fault tolerance,
  tests, local development, `.env`.
- Checked: 35 tests in the six projects; fresh `docker compose down -v` + `up -d --build` → 9 healthy containers and
  the full flow through the gateway.
