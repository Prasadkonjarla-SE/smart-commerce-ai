# java-backend

All Java / Spring Boot services for SmartCommerce AI.

```
java-backend/
├── pom.xml           aggregator: builds and tests every service
├── mvnw, mvnw.cmd    Maven wrapper for all services (no Maven install needed)
├── db/migration/     Flyway scripts for the shared PostgreSQL database
├── product-service/  catalog, pricing, inventory          (port 8080)
└── user-service/     registration, login, JWT issuance     (port 8081)
```

New services (order-service, api-gateway) go here too: add the folder and list it under
`<modules>` in `pom.xml`.

## Database migrations

There is one copy of the Flyway scripts, in `db/migration/`. Each service packages them into
its jar (`shared.migrations.dir` in its `pom.xml`), so whichever service starts first applies
them; the others see the schema as up to date. Flyway's lock makes concurrent starts safe.
Every service runs Hibernate with `ddl-auto=validate`. Add a new change as the next
`V<n>__description.sql`; never edit a script that has already been applied.

## Build and test

Requires Java 21 and Docker (for Postgres and the Testcontainers-based tests).

```bash
docker compose up -d postgres     # from the repo root
cd java-backend
./mvnw test                       # all services; Windows cmd: mvnw.cmd test
./mvnw -pl user-service test      # one service
./mvnw -pl product-service spring-boot:run
```

See each service's README for its endpoints and configuration.
