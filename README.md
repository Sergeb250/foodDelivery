# Food Delivery Platform: Microservices

The starter food delivery monolith, split into four Spring Boot microservices:
- an API gateway in front of them, with Eureka discovery;
- REST between services through OpenFeign, protected by Resilience4j circuit breakers;
- RabbitMQ events with dead letter queues;
- a separate database for each service.

![Target architecture](Docs/diagrams/02-target-architecture.png)

## Documentation

| Document | Contents |
|----------|----------|
| [`Docs/system-design.md`](Docs/system-design.md) | Architecture, database per service, order flow, messaging, authentication (with diagrams) |
| [`Docs/api-contracts.md`](Docs/api-contracts.md) | Every endpoint with request and response formats, error format, events |
| [`Docs/migration-decision-log.md`](Docs/migration-decision-log.md) | Why each boundary and technology was chosen, known limits |
| [`Docs/user-stories.md`](Docs/user-stories.md) | User stories and acceptance criteria |
| [`phases.md`](phases.md) | What each phase delivered and how it was checked |
| [`postman/`](postman) | End-to-end Postman collection and environment |

## Layout

| Folder | Port | Purpose |
|--------|------|---------|
| `api-gateway/` | 8080 | Single entry point: routing, JWT check, rate limiting, circuit breakers |
| `customer-service/` | 8081 | Accounts (customers, owners, drivers, admins), login, issues JWTs (`customer_db`) |
| `restaurant-service/` | 8082 | Restaurants and menus (`restaurant_db`) |
| `order-service/` | 8083 | Orders (`order_db`); publishes order events |
| `delivery-service/` | 8084 | Deliveries and driver assignment (`delivery_db`); consumes order events |
| `eureka-server/` | 8761 | Service registry |
| `infra/postgres/` | | Creates the four databases on first start |
| `postman/` | | Collection + environment |
| `Docs/` | | Design, API contracts, decision log, diagrams |

## Prerequisites

- Docker Desktop (Compose v2)
- To build or test outside Docker: JDK 21 or newer. No Maven needed; every service has its own Maven wrapper.

## Run everything

```bash
cp .env.example .env            # edit the values if you like
docker compose up -d --build    # first build takes a few minutes
docker compose ps               # wait until all 9 containers are "healthy"
```

Then open:

| URL | What |
|-----|------|
| http://localhost:8080 | API gateway: send every API request here |
| http://localhost:8761 | Eureka dashboard: the four services should be `UP` |
| http://localhost:15672 | RabbitMQ management (user and password from `.env`) |

Right after startup, give Eureka about a minute to share every service's address. Until then a request may answer
`503 "<service> is unavailable, please try again later"`.

Stop with `docker compose down`. Add `-v` to also delete the database and RabbitMQ data; the seed data is created
again on the next start.

## Try it

Demo accounts, all with password `Password123!`:

| Username | Role |
|----------|------|
| `admin` | ADMIN |
| `alice`, `kofi` | CUSTOMER |
| `bob`, `carol` | RESTAURANT_OWNER |
| `dave`, `erin` | DRIVER |

```bash
# log in (returns a token)
curl -s -X POST localhost:8080/api/customers/login -H 'Content-Type: application/json' \
     -d '{"username":"alice","password":"Password123!"}'

# browse (public)
curl -s localhost:8080/api/restaurants?city=Accra

# place an order (replace <token>)
curl -s -X POST localhost:8080/api/orders -H 'Authorization: Bearer <token>' -H 'Content-Type: application/json' \
     -d '{"restaurantId":1,"items":[{"menuItemId":1,"quantity":2}]}'
```

The order answers at once with `deliveryStatus: "PENDING"`. A moment later `GET /api/orders/{id}` shows the driver
that delivery-service assigned after receiving `OrderPlacedEvent`.

### Postman

Import `postman/food-delivery.postman_collection.json` and `postman/food-delivery-local.postman_environment.json`,
choose the environment, and run folders 1–7 in order. Folder 8 explains manual fault-tolerance checks (stop a
container, send the request, start it again). From the command line:

```bash
npx newman run postman/food-delivery.postman_collection.json \
  -e postman/food-delivery-local.postman_environment.json \
  --folder "1. Auth" --folder "2. Full order flow" --folder "3. Customers" --folder "4. Restaurants" \
  --folder "5. Orders" --folder "6. Deliveries" --folder "7. Gateway: security and rate limiting"
```

### Fault tolerance

```bash
docker stop fd-delivery-service    # orders are still accepted; their event waits in RabbitMQ
docker start fd-delivery-service   # the waiting event is processed, the delivery appears

docker stop fd-restaurant-service  # placing an order: 503 with a clear message, circuit opens after 5 failures
docker exec fd-order-service wget -qO- http://localhost:8083/actuator/circuitbreakers
docker start fd-restaurant-service
```

## Build and test

```bash
cd order-service
./mvnw verify                      # Windows: .\mvnw.cmd verify
```

Tests use an in-memory H2 database and mock the other services and RabbitMQ, so nothing else needs to run.

| Service | Tests |
|---------|-------|
| customer-service | 5 |
| restaurant-service | 4 |
| order-service | 11 |
| delivery-service | 9 |
| api-gateway | 5 |
| eureka-server | 1 |

## Run one service outside Docker (development)

```bash
docker compose up -d postgres rabbitmq eureka-server
cd customer-service && ./mvnw spring-boot:run
```

Start the other services the same way, each in its own terminal. Without the `docker` profile they use `localhost`
for PostgreSQL, RabbitMQ and Eureka. Each service's Swagger UI is then at `http://localhost:<port>/swagger-ui.html`.
(The gateway also needs Redis on `localhost:6379`, which compose does not publish: run the gateway in Docker.)

## Environment variables (`.env`)

| Variable | Default | Purpose |
|----------|---------|---------|
| `DB_USERNAME` / `DB_PASSWORD` | `postgres` / `postgres` | PostgreSQL credentials |
| `DB_PORT` | `5432` | Host port for PostgreSQL |
| `JWT_SECRET` | none in Docker (required) | HMAC key shared by customer-service (signs), the gateway and the services (check). 32+ characters |
| `SEED_PASSWORD` | `Password123!` | Password of the seeded demo accounts |
| `RABBITMQ_USER` / `RABBITMQ_PASSWORD` | `guest` / `guest` (`.env.example`: `fooddelivery`) | RabbitMQ user, created by the container and used by the services |
| `SERVER_PORT` | per service | Override a service's port (outside Docker) |
