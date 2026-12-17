# System Design

Each image is in [`diagrams/`](diagrams/) as an editable `.svg` and a rendered `.png`.

## 1. Before: the starter monolith

![Monolith](diagrams/01-monolith-current.png)

One JAR on port 8080 and one database (`food_delivery_db`). `OrderService` reads the customer, restaurant and menu-item
tables directly, then calls `DeliveryService` and `NotificationService` inside the same transaction. Each notification
sleeps 400 ms, so placing an order blocks for more than a second, and a bug in delivery code can fail the whole order.

## 2. Target architecture

![Target architecture](diagrams/02-target-architecture.png)

| Component | Port | Owns |
|-----------|------|------|
| api-gateway | 8080 | Routing, JWT check, rate limiting, circuit breakers. No database |
| customer-service | 8081 | `customer_db`: customers, drivers, owners, admins; register/login, issues JWT |
| restaurant-service | 8082 | `restaurant_db`: restaurants, menu items |
| order-service | 8083 | `order_db`: orders, order items |
| delivery-service | 8084 | `delivery_db`: deliveries; notifications (log lines) |
| eureka-server | 8761 | Service registry |
| PostgreSQL | 5432 | One container, four databases |
| RabbitMQ | 5672 / 15672 | Event bus / management UI |
| Redis | (internal) | Rate limiter counters for the gateway |

In Docker only the gateway (8080), Eureka (8761), RabbitMQ (5672, 15672) and PostgreSQL (5432) are published. The four
services are reached through the gateway; their ports exist only on the compose network.

## 3. Database per service

![ERD](diagrams/03-database-per-service-erd.png)

Foreign keys that crossed domains in the monolith become plain ID columns:

| Monolith FK | Becomes | Checked by |
|-------------|---------|------------|
| `restaurants.owner_id → customers` | `owner_id` | owner is the logged-in user (JWT) |
| `orders.customer_id → customers` | `customer_id` | Feign → customer-service |
| `orders.restaurant_id → restaurants` | `restaurant_id` | Feign → restaurant-service |
| `order_items.menu_item_id → menu_items` | `menu_item_id` + name and price snapshot | Feign → restaurant-service |
| `deliveries.order_id → orders` | `order_id` (unique) | taken from `OrderPlacedEvent` / Feign → order-service |
| `deliveries.driver_id → customers` | `driver_id` | Feign → customer-service (role DRIVER) |

Copied values (purple in the diagram) let a service answer by itself. Two examples: the price at order time, and the
restaurant owner id that decides who may view an order.

## 4. Order flow

![Order flow](diagrams/04-order-flow-sequence.png)

- **A (sync):** the gateway checks the JWT and the rate limit. order-service then validates the customer and the menu
  through Feign, saves the order, publishes `OrderPlacedEvent` and returns `201` right away.
- **B (async):** delivery-service consumes the event, picks a free driver and saves the delivery. Its status is
  `ASSIGNED`, or `PENDING` when no driver is free.
- **C:** the driver updates the delivery status. delivery-service publishes `DeliveryStatusUpdatedEvent`, and
  order-service moves the order to `OUT_FOR_DELIVERY` or `DELIVERED`.

## 5. Messaging and fault tolerance

![Messaging and resilience](diagrams/05-messaging-and-resilience.png)

| Event | Routing key | Publisher | Queue → consumer |
|-------|-------------|-----------|------------------|
| `OrderPlacedEvent` | `order.placed` | order-service | `delivery.order-placed` → delivery-service |
| `OrderCancelledEvent` | `order.cancelled` | order-service | `delivery.order-cancelled` → delivery-service |
| `DeliveryStatusUpdatedEvent` | `delivery.status-updated` | delivery-service | `order.delivery-status-updated` → order-service |

Every queue has a dead letter queue (`<queue>.dlq`) reached through `food-delivery.dlx`; a message goes there after 3
failed attempts. Every Feign client and every gateway route has a Resilience4j circuit breaker (one per called service)
and a fallback that returns a clear `503` instead of hanging. The driver-list fallback degrades instead: the delivery is
created `PENDING` and an admin assigns a driver later.

## 6. Authentication across services

1. customer-service issues the JWT at login (HS256, shared `JWT_SECRET`). Claims: `userId`, `role`, `name` and
   `sub` (username).
2. The gateway validates the token on every non-public request and answers `401` itself when it is missing or
   invalid. It forwards the request with the same `Authorization` header.
3. Each service validates the token again and applies its own rules (only the restaurant owner may confirm an order,
   only the assigned driver may update a delivery). See decision D11 in the [migration log](migration-decision-log.md)
   for why services do not trust gateway headers instead.
4. On Feign calls the caller's token is forwarded, so the called service checks the real user. `/internal/**`
   endpoints are not routed by the gateway and need no token.
