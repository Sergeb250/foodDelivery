# API contracts

All client requests go to the gateway: `http://localhost:8080`. The gateway routes by path prefix; the service
ports (8081–8084) are only reachable inside the Docker network. Each service also serves its OpenAPI page at
`/swagger-ui.html` when it is started on its own (`./mvnw spring-boot:run`).

## Common rules

**Authentication.** `POST /api/customers/login` returns a JWT. Send it as `Authorization: Bearer <token>`. Public
(no token): register, login, every `GET /api/restaurants/**`, `/actuator/health`. Everything else without a valid
token → `401` from the gateway.

**Roles:** `CUSTOMER`, `RESTAURANT_OWNER`, `DRIVER`, `ADMIN` (in the token). A wrong role or someone else's data →
`403`.

**Errors** (every service and the gateway use the same shape):
```json
{
  "timestamp": "2026-12-14T15:20:42.666Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Menu item 8 does not belong to restaurant 1",
  "path": "/api/orders",
  "fieldErrors": { "password": "size must be between 8 and 100" }
}
```
`fieldErrors` appears only for validation errors.

| Status | Meaning |
|--------|---------|
| 400 | invalid body, or a business rule refused the request |
| 401 | no token / invalid or expired token / wrong password |
| 403 | authenticated, but not allowed |
| 404 | not found (also returned by the gateway for unrouted paths such as `/internal/**`) |
| 409 | conflict (username or email already taken) |
| 429 | rate limit on `POST /api/orders` (5 at once per user, then 1 per second) |
| 503 | a needed service is down or its circuit breaker is open: `"<service> is unavailable, please try again later"` |

Dates are ISO-8601 (`2026-12-14T15:02:56.061`). Money is a decimal number (`65.00`).

---

## customer-service (`/api/customers/**`)

| Method | Path | Who | Body | Response |
|--------|------|-----|------|----------|
| POST | `/api/customers/register` | public | RegisterRequest | `201` AuthResponse |
| POST | `/api/customers/login` | public | `{ "username", "password" }` | `200` AuthResponse / `401` |
| GET | `/api/customers/me` | any user | – | `200` Customer |
| GET | `/api/customers/{id}` | that user or ADMIN | – | `200` Customer |
| PUT | `/api/customers/{id}` | that user or ADMIN | UpdateCustomerRequest | `200` Customer |
| GET | `/api/customers` | ADMIN | – | `200` Customer[] |

**RegisterRequest**
```json
{
  "username": "kwame",              // required, 3-50 characters, unique
  "email": "kwame@example.com",     // required, valid email, unique
  "password": "Password123!",       // required, 8-100 characters
  "firstName": "Kwame",             // required
  "lastName": "Boateng",            // required
  "phone": "+233200000010",
  "deliveryAddress": "7 Ring Road", // used when an order has no address
  "city": "Accra",
  "role": "CUSTOMER"                // optional: CUSTOMER (default), RESTAURANT_OWNER, DRIVER. Never ADMIN.
}
```

**UpdateCustomerRequest:** `email` (required), `firstName` (required), `lastName` (required), `phone`,
`deliveryAddress`, `city`.

**AuthResponse**
```json
{ "token": "eyJhbGciOi...", "tokenType": "Bearer", "expiresInMs": 86400000, "customer": { /* Customer */ } }
```

**Customer**
```json
{ "id": 2, "username": "alice", "email": "alice@example.com", "firstName": "Alice", "lastName": "Mensah",
  "phone": "+233200000002", "deliveryAddress": "12 Oxford Street, Osu", "city": "Accra", "role": "CUSTOMER",
  "createdAt": "2026-12-14T14:50:01.123" }
```

**Internal (other services only, not routed by the gateway):**

| Method | Path | Used by | Response |
|--------|------|---------|----------|
| GET | `/internal/customers/drivers` | delivery-service, to pick a free driver | `[{ "id", "fullName", "phone" }]` |
| GET | `/internal/customers/drivers/{id}` | delivery-service, admin assigns a driver | `{ "id", "fullName", "phone" }` / `404` |

The token carries the claims `userId`, `role`, `name` (full name) and `sub` (username). It is signed with HS256
and the shared `JWT_SECRET`.

---

## restaurant-service (`/api/restaurants/**`)

| Method | Path | Who | Body | Response |
|--------|------|-----|------|----------|
| GET | `/api/restaurants?city=&cuisine=` | public | – | `200` Restaurant[] (active ones; both filters optional) |
| GET | `/api/restaurants/{id}` | public | – | `200` Restaurant / `404` |
| GET | `/api/restaurants/{id}/menu?availableOnly=false` | public | – | `200` MenuItem[] |
| GET | `/api/restaurants/{id}/menu/{itemId}` | public | – | `200` MenuItem / `404` |
| POST | `/api/restaurants` | RESTAURANT_OWNER, ADMIN | RestaurantRequest | `201` Restaurant (the caller becomes the owner) |
| PUT | `/api/restaurants/{id}` | its owner, ADMIN | RestaurantRequest | `200` Restaurant |
| POST | `/api/restaurants/{id}/menu` | its owner, ADMIN | MenuItemRequest | `201` MenuItem |
| PUT | `/api/restaurants/{id}/menu/{itemId}` | its owner, ADMIN | MenuItemRequest | `200` MenuItem |
| DELETE | `/api/restaurants/{id}/menu/{itemId}` | its owner, ADMIN | – | `204` |

**RestaurantRequest:** `name` (required), `description`, `cuisineType` (required), `address` (required), `city`
(required), `phone`, `estimatedDeliveryMinutes` (≥ 1), `active` (default `true`).

**MenuItemRequest:** `name` (required), `description`, `price` (required, ≥ 0.01), `category`, `available`
(default `true`).

**Restaurant**
```json
{ "id": 1, "name": "Mama's Trattoria", "description": "Wood-fired pizza and fresh pasta", "cuisineType": "Italian",
  "address": "45 Cantonments Road", "city": "Accra", "phone": "+233300000001", "active": true,
  "estimatedDeliveryMinutes": 35, "ownerId": 4, "ownerName": "Bob Owusu" }
```

**MenuItem**
```json
{ "id": 1, "restaurantId": 1, "name": "Margherita Pizza", "description": "Tomato, mozzarella, basil", "price": 65.00,
  "category": "Pizza", "available": true }
```

---

## order-service (`/api/orders/**`)

| Method | Path | Who | Body | Response |
|--------|------|-----|------|----------|
| POST | `/api/orders` | any user (rate limited) | PlaceOrderRequest | `201` Order |
| GET | `/api/orders/my` | any user | – | `200` Order[] (own orders, newest first) |
| GET | `/api/orders/incoming` | RESTAURANT_OWNER, ADMIN | – | `200` Order[] (all orders of the caller's restaurants) |
| GET | `/api/orders/restaurant/{restaurantId}` | that restaurant's owner, ADMIN | – | `200` Order[] |
| GET | `/api/orders/{id}` | its customer, restaurant owner, driver, ADMIN | – | `200` Order |
| PATCH | `/api/orders/{id}/status` | restaurant owner, ADMIN | `{ "status": "CONFIRMED" }` | `200` Order |
| POST | `/api/orders/{id}/cancel` | its customer, ADMIN | – | `200` Order |

**PlaceOrderRequest**
```json
{
  "restaurantId": 1,
  "items": [ { "menuItemId": 1, "quantity": 2 } ],  // at least one; quantity 1-50
  "deliveryAddress": "12 Oxford Street, Osu",       // optional: falls back to the customer's saved address
  "specialInstructions": "Ring the bell"            // optional, max 500 characters
}
```
Rules (checked through Feign): the customer exists, the restaurant exists (`404`) and is active, every item belongs
to that restaurant and is available (`400`). Prices come from restaurant-service, never from the client. After
saving, `OrderPlacedEvent` is published and the response returns at once with `deliveryStatus: "PENDING"`.

**Order**
```json
{ "id": 1, "status": "PLACED", "customerId": 2, "customerName": "Alice Mensah", "restaurantId": 1,
  "restaurantName": "Mama's Trattoria",
  "items": [ { "menuItemId": 1, "menuItemName": "Margherita Pizza", "quantity": 2, "unitPrice": 65.00, "subtotal": 130.00 } ],
  "totalAmount": 130.00, "deliveryAddress": "12 Oxford Street, Osu", "specialInstructions": null,
  "deliveryId": 1, "deliveryStatus": "ASSIGNED", "driverName": "Dave Tetteh",
  "createdAt": "2026-12-14T15:02:56.061", "updatedAt": "2026-12-14T15:02:56.300" }
```

**Order status**
```
PLACED → CONFIRMED → PREPARING → READY_FOR_PICKUP   (restaurant owner, forward only, steps may be skipped)
       → OUT_FOR_DELIVERY → DELIVERED               (set by delivery events: driver picked up / delivered)
PLACED or CONFIRMED → CANCELLED                     (customer; publishes OrderCancelledEvent)
```

---

## delivery-service (`/api/deliveries/**`)

| Method | Path | Who | Body | Response |
|--------|------|-----|------|----------|
| GET | `/api/deliveries?status=` | ADMIN | – | `200` Delivery[] (optional status filter) |
| GET | `/api/deliveries/my` | any user | – | `200` Delivery[]: a driver's assigned deliveries, or a customer's own |
| GET | `/api/deliveries/order/{orderId}` | customer, restaurant owner, driver, ADMIN | – | `200` Delivery / `404` |
| GET | `/api/deliveries/{id}` | same | – | `200` Delivery |
| PUT | `/api/deliveries/{id}/driver` | ADMIN | `{ "driverId": 7 }` | `200` Delivery (only while PENDING/ASSIGNED and the order is open) |
| PATCH | `/api/deliveries/{id}/status` | the assigned DRIVER, ADMIN | `{ "status": "PICKED_UP" }` | `200` Delivery |

Deliveries are never created through the API: delivery-service creates one for each `OrderPlacedEvent` and assigns
the first free driver (status `ASSIGNED`), or leaves it `PENDING` when every driver is busy.

**Delivery status:** `PENDING → ASSIGNED → PICKED_UP → DELIVERED`, or `CANCELLED` when the order is cancelled before
pickup.

**Delivery**
```json
{ "id": 1, "status": "ASSIGNED", "orderId": 1, "orderTotal": 130.00, "restaurantName": "Mama's Trattoria",
  "pickupAddress": "45 Cantonments Road, Accra", "customerId": 2, "customerName": "Alice Mensah",
  "customerPhone": "+233200000002", "deliveryAddress": "12 Oxford Street, Osu", "driverId": 6,
  "driverName": "Dave Tetteh", "driverPhone": "+233200000006", "createdAt": "...", "assignedAt": "...",
  "pickedUpAt": null, "deliveredAt": null }
```

---

## Events (RabbitMQ, JSON)

Exchange `food-delivery.events` (topic). Every queue dead-letters through `food-delivery.dlx` to `<queue>.dlq`
after 3 failed attempts.

| Event | Routing key | Queue | Body |
|-------|-------------|-------|------|
| OrderPlacedEvent | `order.placed` | `delivery.order-placed` | `{ "orderId", "customerId", "customerName", "customerPhone", "restaurantOwnerId", "restaurantName", "orderTotal", "pickupAddress", "deliveryAddress" }` |
| OrderCancelledEvent | `order.cancelled` | `delivery.order-cancelled` | `{ "orderId" }` |
| DeliveryStatusUpdatedEvent | `delivery.status-updated` | `order.delivery-status-updated` | `{ "orderId", "deliveryId", "status", "driverId", "driverName" }` |

`DeliveryStatusUpdatedEvent` is sent when a delivery is created (PENDING or ASSIGNED), assigned by an admin, picked
up and delivered.

---

## Operations endpoints

| URL | What |
|-----|------|
| `http://localhost:8080/actuator/health` | gateway health |
| `http://localhost:8080/actuator/circuitbreakers` | gateway circuit breakers (one per route) |
| `http://localhost:8761` | Eureka dashboard: registered instances |
| `http://localhost:15672` | RabbitMQ management (user from `.env`): queues, DLQs, messages |
| inside Docker: `http://<service>:<port>/actuator/circuitbreakers`, `/actuator/circuitbreakerevents` | order-service and delivery-service Feign circuit breakers |
