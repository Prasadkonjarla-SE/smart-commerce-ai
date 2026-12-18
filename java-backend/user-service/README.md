# user-service

Identity and authentication for SmartCommerce AI: registration, login, HS256 JWT issuance and
the current-user endpoint. Java 21, Spring Boot 4.2, Spring Security 7.2. Default port **8081**.

## Endpoints

| Method | Path                  | Auth          | Result |
|--------|-----------------------|---------------|--------|
| POST   | `/api/users/register` | public        | `201` profile + JWT. Always assigns `CUSTOMER`; `409` if the email exists (case-insensitive) |
| POST   | `/api/users/login`    | public        | `200` profile + JWT; `401` with the same message for unknown email, wrong password or disabled account |
| GET    | `/api/users/me`       | Bearer JWT    | `200` current user, loaded by the token's `userId`; `401` if the token is missing, forged or expired |
| GET    | `/actuator/health`, `/actuator/prometheus` | public | health and metrics |

Token claims: `sub` and `userId` (user UUID), `email`, `roles` (e.g. `["SUPPORT_AGENT"]`), `iss`,
`iat`, `exp`, `jti`. Other services validate tokens with the same `JWT_SECRET` and map `roles` to
`ROLE_*` authorities.

Every error is an RFC 7807 `application/problem+json` body with a `correlationId`; stack traces and
exception messages are never returned. Every response carries `X-Request-Id` (the caller's value if
it is 1-64 characters of `A-Z a-z 0-9 . _ : -`, otherwise a new UUID). The id is in the logs as
`correlationId`.

Metrics (Prometheus names): `auth_login_total{outcome="success|failure"}` and
`auth_registration_total{outcome="success|conflict"}`.

## Configuration

| Variable            | Default                                             |
|---------------------|-----------------------------------------------------|
| `SERVER_PORT`       | `8081`                                              |
| `DB_URL`            | `jdbc:postgresql://localhost:5433/smartcommerce`    |
| `DB_USERNAME`       | `sc_admin`                                          |
| `DB_PASSWORD`       | `smartcommerce` (the docker-compose default)        |
| `FLYWAY_ENABLED`    | `true`                                              |
| `JWT_SECRET`        | built-in dev-only value (startup logs a warning). **Set your own anywhere shared**: at least 32 bytes, e.g. `openssl rand -base64 48` |
| `JWT_EXPIRATION_MS` | `3600000` (1 hour)                                  |
| `JWT_ISSUER`        | `smart-commerce-user-service`                       |

## Database migrations

The Flyway scripts live in one place, `java-backend/db/migration`, and this
module packages them from there (see `shared.migrations.dir` in `pom.xml`) instead of keeping a
copy. Whichever service starts first applies them; Flyway's lock makes concurrent starts safe.
Hibernate runs with `ddl-auto=validate`, so a mapping that drifts from the schema fails at startup.

## Run locally

Requires Java 21 and Docker (no Maven install needed; use the wrapper in `java-backend/`).

```bash
docker compose up -d postgres                   # from the repo root
cd java-backend
./mvnw -pl user-service spring-boot:run         # Windows cmd: mvnw.cmd -pl user-service spring-boot:run
```

Seeded accounts (from `V2__seed_sample_data.sql`, local use only):
`customer@smartcommerce.test` / `Customer@123`, `agent@smartcommerce.test` / `Agent@123`,
`admin@smartcommerce.test` / `Admin@123`.

## Verify

```bash
./mvnw -pl user-service test   # from java-backend/; integration tests on a throwaway pgvector container (needs Docker)

curl -s -X POST localhost:8081/api/users/login -H 'Content-Type: application/json' \
  -d '{"email":"agent@smartcommerce.test","password":"Agent@123"}'
# copy accessToken, then:
curl -s localhost:8081/api/users/me -H "Authorization: Bearer <accessToken>" -H 'X-Request-Id: demo-1' -i
curl -s localhost:8081/actuator/prometheus | grep auth_login_total
```
