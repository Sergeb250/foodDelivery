# Migration decision log

Why the monolith was cut where it was, and the choices made on the way. One entry per decision: the context, what
was decided, and what it costs. Phases refer to [`phases.md`](../phases.md).

---

## Service boundaries

### D1. Four services, one per business capability (Phase 1)
**Context.** The monolith has four groups of tables and code that change for different reasons: accounts,
restaurant catalogue, ordering, delivery.
**Decision.** customer-service, restaurant-service, order-service, delivery-service. Each owns its tables, its
code and its API.

| Service | Why it is its own service |
|---------|---------------------------|
| customer | Identity and login are needed by everyone but change rarely. One place issues tokens. |
| restaurant | The catalogue is read far more than anything else (browsing). It can be scaled and cached alone, and it keeps working when ordering is down. |
| order | The core transaction: validates and prices orders and owns the order lifecycle. |
| delivery | Driver assignment and tracking is a separate workflow with its own pace, and it is the slow part of placing an order in the monolith. |

**Cost.** Four deployables, network calls where the monolith had joins.

### D2. Drivers, owners and admins stay in customer-service (Phase 1)
**Context.** In the monolith a driver is a `Customer` row with role `DRIVER`.
**Decision.** Keep it that way: one account table, one login, roles in the token. No separate driver service.
**Why.** A driver service would only hold name and phone. Splitting accounts would mean two logins and two token
issuers.
**Cost.** delivery-service asks customer-service for the driver list (`/internal/customers/drivers`).

### D3. Menu items stay with restaurants (Phase 1)
**Decision.** `menu_items → restaurants` is the one foreign key that stays inside a service.
**Why.** A menu item never exists without its restaurant and they always change together.

### D4. Notifications stay as log lines inside order- and delivery-service (Phases 1, 6)
**Context.** The monolith's `NotificationService` only logs, after a 400 ms simulated delay.
**Decision.** No notification service. Each service logs its own notifications, in the background (`@Async`)
since Phase 6.
**Why.** A fifth service would carry no data and no rules. A real email/SMS provider would be added later as a
consumer of the existing events.

---

## Data

### D5. Database per service, one PostgreSQL server (Phase 1)
**Decision.** `customer_db`, `restaurant_db`, `order_db`, `delivery_db` in one PostgreSQL container. Each service
has credentials and a URL for its own database only.
**Why.** Separate databases make a hidden join or a shared table impossible, while one server keeps local setup
light.
**Cost.** No cross-service transactions or joins. In production each database could move to its own server
without code changes.

### D6. Foreign keys become ids plus copied values (Phase 1)
**Context.** Orders referenced customers, restaurants and menu items through foreign keys.
**Decision.** Keep the id (`customer_id`, `restaurant_id`, `menu_item_id`, `order_id`, `driver_id`) and copy the
values the service needs to answer on its own:
- order items keep the name and **price at order time**;
- orders keep the restaurant owner id (who may confirm), customer name and the delivery snapshot;
- deliveries keep the customer and driver names and phones.

**Why.** Reading an order never needs another service, and a later price change does not alter past orders.
**Cost.** Copies can be out of date (a customer renames themselves). Accepted: they describe the moment of the order.

---

## Communication

### D7. Synchronous REST with OpenFeign where an answer is needed now (Phase 2)
**Decision.** order-service calls customer- and restaurant-service while placing an order; delivery-service calls
customer-service (drivers) and order-service (order status before an admin assigns a driver).
**Why.** An order cannot be accepted without a valid customer and current prices. Declarative Feign interfaces are
small and read like the controller they call.
**Cost.** The caller depends on the callee being up. Handled by D11 and D12.

### D8. The caller's token is forwarded on Feign calls (Phase 2)
**Decision.** A `RequestInterceptor` copies the `Authorization` header. The called service applies its own access
rules to the real user.
**Exception.** `/internal/**` in customer-service is open without a token (Phase 6), because a message listener
has no user token. It is protected at network level (D10).

### D9. Events with RabbitMQ for everything that does not need an immediate answer (Phase 6)
**Context.** In the monolith, placing an order waited for delivery creation and two notifications: 1.3 to 2.4 s,
and it failed when the delivery code failed.
**Decision.** order-service publishes `OrderPlacedEvent` / `OrderCancelledEvent`; delivery-service publishes
`DeliveryStatusUpdatedEvent`. Topic exchange, one queue per consumer, JSON messages.
**Why.** Placing an order now takes 33–38 ms and works while delivery-service is down; the event waits in the
queue.
**Details.**
- Events are sent after the database commit (`@TransactionalEventListener`), so no event announces a rolled-back
  change.
- Consumers are idempotent (one delivery per order).
- 3 attempts, then the message goes to a dead letter queue instead of blocking the queue or being lost.

**Cost.** Eventual consistency: just after placing, the order shows delivery `PENDING`; the driver appears about
100 ms later. Clients poll the order or delivery to see it.

---

## Infrastructure

### D10. API gateway as the single entry point (Phase 5, ports closed in Phase 6)
**Decision.** Spring Cloud Gateway on 8080 routes `/api/{customers,restaurants,orders,deliveries}/**` with
`lb://` through Eureka. It checks the JWT and rate-limits order placement. The four service ports are not
published by Docker.
**Why.** Clients know one URL. Invalid tokens are rejected before reaching a service. `/internal/**` is
unreachable from outside.

### D11. Services keep validating the token too (Phase 5)
**Context.** The plan was to let the gateway validate tokens and pass `X-User-Id` / `X-User-Role` headers.
**Decision.** The gateway validates and forwards the token unchanged; each service still validates it.
**Why.** Headers can be forged by anyone who reaches a service directly, and Feign forwards tokens between
services anyway. Validating an HS256 token costs microseconds.
**Cost.** The JWT secret is configured in five places (one `.env` value).

### D12. Redis for the rate limiter (Phase 5)
**Decision.** Spring Cloud Gateway's `RequestRateLimiter` with `RedisRateLimiter`, 5 requests at once per user, then
1 per second, on `POST /api/orders` only.
**Why.** Built-in and configuration-only. The limit is per user (from the token), not per IP. The counters are
shared if several gateway instances run.
**Rejected.** An in-memory limiter: less infrastructure, but per instance and custom code.

### D13. Eureka for discovery (Phase 4)
**Decision.** Every service registers by IP; Feign clients and gateway routes use service names only.
**Cost.** Eureka's caches mean a new or moved instance is seen after up to about a minute. Self-preservation is
off so stopped services leave the registry.

### D14. Resilience4j circuit breakers with fallbacks (Phase 7)
**Decision.** One circuit per called service, in order-service and delivery-service (Feign) and in the gateway (each
route):
- 10-call window, 5 calls minimum, 50% failure threshold, 10 s open, 3 half-open test calls;
- 404/400/403 answers are not failures;
- fallbacks return `503 "<service> is unavailable, please try again later"`;
- the driver-list fallback degrades: the delivery is created `PENDING` and an admin assigns a driver later.

**Why.** After 5 failed calls to a dead service, callers get an answer in milliseconds instead of waiting for
timeouts, and threads are not tied up.

### D15. Docker Compose with a `docker` profile (Phase 3)
**Decision.** Multi-stage Dockerfiles (JDK build, JRE run, non-root user). One compose file starts everything with
health-based ordering. `application-docker.yml` holds only the host names that differ from local runs.

---

## Known limits and next steps
- **Outbox.** If RabbitMQ is down at the moment an order is committed, the event is only logged. Next step: write
  events to an outbox table in the same transaction and publish them from a scheduler.
- **Cancel right after placing.** `order.placed` and `order.cancelled` use different queues, so a cancel processed
  first could leave a delivery for a cancelled order. order-service already ignores updates for cancelled orders.
  A single queue per order (or a check on the order) would close the gap.
- **Pending deliveries.** A delivery left `PENDING` (no free driver) is not retried automatically. An admin assigns
  a driver; a scheduled job could retry.
- **Secrets.** `.env` is fine locally. In production the JWT secret and passwords would come from a secret store,
  and the services would be tested against real PostgreSQL (Testcontainers) instead of H2.
