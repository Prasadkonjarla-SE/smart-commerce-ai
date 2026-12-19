# order-service

Orders, payments, shipments, support incidents and human approvals for SmartCommerce AI.
Java 21, Spring Boot 4.2, Spring Security 7.2, Spring Kafka 4.2. Default port **8082**.

It validates the JWTs issued by user-service (same `JWT_SECRET` and issuer); it never issues tokens.

## Endpoints

| Method | Path | Who | Result |
|---|---|---|---|
| POST | `/api/orders` | `CUSTOMER` | `201` order. Prices come from the catalog, stock is reserved atomically, payment is recorded; `409` if any item is out of stock (nothing is reserved), `404` for an unknown product |
| GET | `/api/orders?page=&size=` | any signed-in user | Customers get their own orders; `SUPPORT_AGENT`/`ADMIN` get all. Newest first, max 100 per page |
| GET | `/api/orders/{id}` | any signed-in user | Items, payments, shipments and incidents. Another customer's order returns `404` |
| POST | `/api/orders/{id}/incidents` | `CUSTOMER` (own order) | `201` incident. With `requestedAction` REFUND, REPLACEMENT or CANCELLATION it is `PENDING_APPROVAL`; without one (e.g. a late delivery) it is `OPEN`. Cancelling a shipped or delivered order returns `409` |
| POST | `/api/orders/incidents/{incidentId}/decision` | `SUPPORT_AGENT`, `ADMIN` (`@PreAuthorize`) | Approves or rejects; writes an `approval_audit` row (actor, role, decision, reason, `X-Request-Id`). `403` for customers, `409` if nothing is awaiting approval or it was already decided |

Example bodies:

```json
POST /api/orders
{"items":[{"productId":"b0000000-0000-4000-8000-000000000004","quantity":2}],
 "shippingAddress":"12 MG Road, Bengaluru","paymentMethod":"CARD"}

POST /api/orders/{id}/incidents
{"category":"DAMAGED_ITEM","requestedAction":"REFUND","description":"Arrived cracked"}

POST /api/orders/incidents/{incidentId}/decision
{"decision":"APPROVED","reason":"Photos confirm the damage"}
```

Payment is a **mock** step for now: `COD` gives a `PENDING` payment and order; every other method is
`CAPTURED` immediately with a `mock_…` reference. Approving an incident records the decision and
publishes an event; carrying out the refund, replacement or cancellation is a later step.

## Stock reservation

Order creation runs in one transaction. For each product, in a fixed order, it runs
`UPDATE products SET stock_quantity = stock_quantity - n WHERE id = ? AND active AND stock_quantity >= n`.
If any update matches no row, the whole transaction rolls back, so stock never goes negative and
a failed order reserves nothing. `products` belongs to product-service; this is the only write
order-service makes to it, and the reserved quantities are in the `ORDER_CREATED` event.

## Kafka events

Events are sent only **after the database transaction commits**, as plain JSON (no Java type
headers), with the request's correlation id in the `X-Request-Id` Kafka header. Each body has a
unique `eventId` (for consumer deduplication), `eventType` and `occurredAt`.

| Topic | Key | eventType |
|---|---|---|
| `commerce.order.events` | orderId | `ORDER_CREATED` |
| `commerce.incident.events` | incidentId | `INCIDENT_SUBMITTED`, `INCIDENT_DECISION` |

Delivery is at most once if the process stops between commit and send; a transactional outbox
table would close that gap. If Kafka is down, sends fail within about 3 seconds, are logged and
counted, and the API call still succeeds.

## Metrics

Prometheus names (all tags are enum values, never ids): `orders_created_total{payment_method}`,
`orders_rejected_total{reason}`, `incidents_submitted_total{category}`,
`incident_decisions_total{decision,role}`, `kafka_publish_total{topic,outcome}`.

## Configuration

| Variable | Default |
|---|---|
| `SERVER_PORT` | `8082` |
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | `jdbc:postgresql://localhost:5433/smartcommerce` / `sc_admin` / `smartcommerce` |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` |
| `JWT_SECRET` / `JWT_ISSUER` | must match user-service (dev-only default) / `smart-commerce-user-service` |
| `FLYWAY_ENABLED` | `true` |

## Run and test

```bash
docker compose up -d postgres kafka        # from the repo root
cd java-backend
./mvnw -pl order-service spring-boot:run
./mvnw -pl order-service test              # Testcontainers Postgres + embedded Kafka
```

Get a token from user-service (`POST /api/users/login`, e.g. `agent@smartcommerce.test` /
`Agent@123`) and send it as `Authorization: Bearer <token>`.
