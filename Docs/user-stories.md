# User Stories: Food Delivery Platform (monolith → microservices)

Source: the project brief. Each story lists its acceptance criteria and the phase that delivers it (see [`../phases.md`](../phases.md)).

| Epic | Story | Phase |
|------|-------|-------|
| 1. Service decomposition and database separation | 1.1 Decompose into four services | Phase 1 |
| | 1.2 REST (OpenFeign) instead of entity relationships | Phase 2 |
| 2. Containerization with Docker | 2.1 Dockerfiles + one-command `docker compose up` | Phase 3 |
| | 2.2 Docker Spring profiles + environment variables | Phase 3 |
| 3. Service discovery and API gateway | 3.1 Eureka service discovery | Phase 4 |
| | 3.2 Spring Cloud Gateway: routing, JWT, rate limiting | Phase 5 |
| 4. Event-driven communication | 4.1 RabbitMQ events + dead letter queue | Phase 6 |
| | 4.2 Resilience4j circuit breakers + fallbacks | Phase 7 |
| 5. Testing and documentation | 5.1 End-to-end Postman tests through the gateway | Phase 8 |
| | 5.2 Architecture, API contracts, migration log, README | Phase 9 |

---

## Epic 1: Service Decomposition and Database Separation

### US 1.1: Decompose the monolith
> As a developer, I want to decompose the monolith into four microservices so that each service can be developed, deployed, and scaled independently.

- [x] Four separate Spring Boot projects, each with its own `pom.xml` and application entry point
- [x] Each service has its own database: `customer_db`, `restaurant_db`, `order_db`, `delivery_db`
- [x] Foreign key relationships replaced with ID references and API calls
- [x] Each service runs on its own port and starts independently

### US 1.2: REST instead of entity relationships
> As a developer, I want to replace direct entity relationships with REST-based communication so that services are loosely coupled and database-independent.

- [x] Order Service calls Restaurant Service via REST to validate menu items and prices before placing an order
- [x] Order Service calls Customer Service via REST to validate customer existence and delivery address
- [x] Delivery Service calls Order Service via REST to fetch order details when assigning a delivery
- [x] OpenFeign clients defined for all inter-service calls
- [x] Graceful error handling when a dependent service is unavailable

## Epic 2: Containerization with Docker

### US 2.1: Containerize every service
> As a DevOps engineer, I want each microservice containerized with Docker so that the entire system can be started with a single command.

- [x] Each microservice has a Dockerfile using multi-stage builds (build and runtime stages)
- [x] A root `docker-compose.yml` defines all services, databases, and infrastructure
- [x] `docker compose up` starts the complete system (4 services + PostgreSQL + RabbitMQ + Eureka + Gateway)
- [x] Health checks configured; services start in correct dependency order

### US 2.2: Docker Spring profiles
> As a developer, I want Docker-specific Spring profiles so that services use container hostnames and environment variables for configuration.

- [x] `application-docker.yml` profiles created for each service with container-aware settings
- [x] Database URLs use Docker service names (e.g. `jdbc:postgresql://postgres:5432/customer_db`)
- [x] Sensitive values passed via environment variables, not hardcoded
- [x] `.dockerignore` files exclude unnecessary build artifacts

## Epic 3: Service Discovery and API Gateway

### US 3.1: Eureka service discovery
> As a developer, I want to implement service discovery with Eureka so that services can find each other dynamically without hardcoded URLs.

- [x] Eureka Server created as a standalone Spring Boot service
- [x] All four microservices register with Eureka on startup
- [x] Eureka dashboard accessible at `http://localhost:8761` showing all registered services
- [x] Services use logical names (e.g. `http://customer-service`) instead of IP and port

### US 3.2: API Gateway
> As a developer, I want an API Gateway so that external clients access all services through a single entry point with centralized routing, authentication, and rate limiting.

- [x] Routes: `/api/customers/**` → Customer, `/api/restaurants/**` → Restaurant, `/api/orders/**` → Order, `/api/deliveries/**` → Delivery
- [x] JWT authentication filter validates tokens at the gateway level
- [x] Gateway integrates with Eureka for load-balanced routing (`lb://customer-service`)
- [x] Rate limiting configured on high-traffic endpoints (order placement)

## Epic 4: Event-Driven Communication

### US 4.1: Events instead of synchronous delivery/notification calls
> As a developer, I want to replace synchronous delivery and notification calls with event-driven messaging so that the order placement flow is not blocked by downstream processing.

- [x] RabbitMQ integrated as the message broker
- [x] Order Service publishes `OrderPlacedEvent` and `OrderCancelledEvent` to a topic exchange
- [x] Delivery Service consumes `OrderPlacedEvent` to create delivery assignments automatically
- [x] Delivery Service publishes `DeliveryStatusUpdatedEvent` when a driver picks up or delivers an order
- [x] Dead letter queue configured for failed message processing

### US 4.2: Circuit breakers
> As a developer, I want to implement circuit breakers on inter-service calls so that one service being down does not cascade failures to the entire system.

- [x] Resilience4j circuit breakers configured on all Feign clients
- [x] Fallback responses defined for each inter-service call (clear error instead of a timeout)
- [x] Circuit breaker states (`CLOSED`, `OPEN`, `HALF-OPEN`) observable via Actuator endpoints
- [x] System remains functional when Delivery Service is down (orders can still be placed)

## Epic 5: Testing and Documentation

### US 5.1: End-to-end testing
> As a QA engineer, I want to test the microservices system end-to-end so that all features work correctly after the migration.

- [x] Postman collection testing all API endpoints through the gateway
- [x] Full order flow: register customer → browse restaurants → place order → delivery assigned → delivery completed
- [x] Event-driven assignment: place order → delivery record appears automatically
- [x] Fault tolerance: stop one service → others continue working

### US 5.2: Documentation
> As a reviewer, I want comprehensive documentation so that the migration decisions and architecture are clearly explained.

- [x] Architecture diagram showing all services, databases, gateway, and message flows
- [x] API contract documentation for each service (endpoints, request and response formats)
- [x] Migration decision log explaining why each boundary was chosen
- [x] README with setup instructions for running the entire system
