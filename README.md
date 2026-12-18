# SellerHub

SellerHub is an event-driven marketplace seller onboarding and product catalog platform built with two Spring Boot 3 microservices: **catalog-service** (Java 17) and **notification-service** (Kotlin). It solves the dual-write problem between database state changes and event publishing by using a MongoDB replica set (`rs0`) with a **Transactional Outbox**, reliable Apache Kafka delivery with Dead-Letter Topics (DLT), per-collection idempotent event consumption, and Prometheus/Grafana observability.

---

## Architecture

```mermaid
flowchart LR
    Client["Client / Admin"] -->|REST + JWT| CS["catalog-service (Java 17, :8081)"]
    Client -->|REST + Admin JWT| NS["notification-service (Kotlin, :8082)"]

    subgraph MongoDB["MongoDB Replica Set (rs0, :27017)"]
        ColCatalog["users, sellers, products"]
        Outbox["outbox_events"]
        Notifs["notifications"]
        Audits["audit_logs"]
    end

    CS -->|"@Transactional"| ColCatalog
    CS -->|"@Transactional"| Outbox
    Outbox -->|"OutboxPublisher (@Scheduled)"| Kafka

    subgraph Kafka["Apache Kafka (:9092 / :29092)"]
        MainTopics["seller.events / product.events"]
        DLT["seller.events.DLT / product.events.DLT"]
    end

    MainTopics -->|"@KafkaListener"| NS
    NS -->|"ExponentialBackOff exhausted"| DLT
    NS -->|"Idempotent save (unique eventId)"| Notifs
    NS -->|"Idempotent save (unique eventId)"| Audits

    Prom["Prometheus (:9090)"] -->|"/actuator/prometheus"| CS
    Prom -->|"/actuator/prometheus"| NS
    Graf["Grafana (:3000)"] -->|PromQL| Prom
```

---

## Tech Stack

| Component | Technology |
|---|---|
| `catalog-service` | Java 17, Spring Boot 3.4.5, Spring Security (JWT + BCrypt), Spring Data MongoDB, Spring Kafka, Springdoc OpenAPI, Maven |
| `notification-service` | Kotlin 1.9.25, Spring Boot 3.4.5, Spring Security (JWT), Spring Data MongoDB, Spring Kafka, Maven |
| Database | MongoDB 7 (single-node replica set `rs0` for ACID transactions) |
| Messaging | Apache Kafka 3.9.0 (KRaft mode) |
| Monitoring | Spring Boot Actuator, Micrometer Prometheus, Prometheus v2.55.1, Grafana 11.3.0 |
| Testing & Coverage | JUnit 5, Mockito, MockMvc, Testcontainers (`mongo:7`, `confluentinc/cp-kafka:7.6.1`), JaCoCo 0.8.12 |
| Containers & CI | Docker, Docker Compose, GitHub Actions |

---

## Quick Start

1. **Clone the repository and configure environment variables:**
   ```bash
   git clone https://github.com/Pavan-create-dot/SellerHub.git
   cd SellerHub
   cp .env.example .env
   ```
   Edit `.env` and set strong values for `JWT_SECRET` (at least 32 characters), `ADMIN_EMAIL`, `ADMIN_PASSWORD`, and `GRAFANA_ADMIN_PASSWORD`.

2. **Start the full stack:**
   ```bash
   docker compose up -d --build
   ```
   This starts MongoDB (`rs0`), Kafka, `catalog-service` (`:8081`), `notification-service` (`:8082`), Prometheus (`:9090`), and Grafana (`:3000`).

3. **Log in as the seeded admin:**
   `catalog-service` seeds an `ADMIN` user on startup from `ADMIN_EMAIL`, `ADMIN_PASSWORD`, and `ADMIN_FULL_NAME`:
   ```bash
   curl -s -X POST http://localhost:8081/api/v1/auth/login \
     -H "Content-Type: application/json" \
     -d '{"email":"admin@sellerhub.local","password":"<your-ADMIN_PASSWORD>"}'
   ```

---

## API Examples (`curl`)

> The examples below use `jq` (or copy the returned `token` and `id` values into shell variables).

### 1. Register & Log In as a Seller
```bash
SELLER_TOKEN=$(curl -s -X POST http://localhost:8081/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@example.com","password":"Password123!","fullName":"Alice Store"}' | jq -r .token)

# Or log in later:
SELLER_TOKEN=$(curl -s -X POST http://localhost:8081/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@example.com","password":"Password123!"}' | jq -r .token)
```

### 2. Create Seller Profile & Approve as Admin
```bash
SELLER_ID=$(curl -s -X POST http://localhost:8081/api/v1/sellers \
  -H "Authorization: Bearer $SELLER_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"businessName":"TechCraft Supplies","description":"Electronics and gadgets","contactEmail":"alice@example.com"}' | jq -r .id)

ADMIN_TOKEN=$(curl -s -X POST http://localhost:8081/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"admin@sellerhub.local","password":"<your-ADMIN_PASSWORD>"}' | jq -r .token)

curl -s -X PATCH "http://localhost:8081/api/v1/admin/sellers/$SELLER_ID/approve" \
  -H "Authorization: Bearer $ADMIN_TOKEN"
```

### 3. Create, Submit, and Approve a Product
```bash
PRODUCT_ID=$(curl -s -X POST http://localhost:8081/api/v1/products \
  -H "Authorization: Bearer $SELLER_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name":"Mechanical Keyboard","description":"Hot-swappable RGB keyboard","category":"ELECTRONICS","price":129.99,"sku":"KB-001","stockQuantity":25}' | jq -r .id)

curl -s -X PATCH "http://localhost:8081/api/v1/products/$PRODUCT_ID/submit" \
  -H "Authorization: Bearer $SELLER_TOKEN"

curl -s -X PATCH "http://localhost:8081/api/v1/admin/products/$PRODUCT_ID/approve" \
  -H "Authorization: Bearer $ADMIN_TOKEN"
```

### 4. View Notifications & Audit Logs (`ADMIN` Only)
```bash
curl -s "http://localhost:8082/api/v1/notifications?recipientId=$SELLER_ID" \
  -H "Authorization: Bearer $ADMIN_TOKEN"

curl -s "http://localhost:8082/api/v1/audit-logs?entityId=$SELLER_ID" \
  -H "Authorization: Bearer $ADMIN_TOKEN"
```

---

## Design Decisions

- **Transactional Outbox:** Writing to MongoDB and then calling Kafka directly can lose events if Kafka is down or the service crashes between the two calls. Instead, `catalog-service` saves the domain change and a `PENDING` record in `outbox_events` inside one MongoDB replica-set transaction, and a scheduled publisher (`OutboxPublisher`) sends `PENDING` events to Kafka and marks them `SENT`.
- **Per-Collection Idempotency:** `notification-service` writes each consumed event to two separate collections: `notifications` and `audit_logs`. Both collections have their own unique index on `eventId` and catch `DuplicateKeyException` as a safe no-op, so if the first write succeeds and the second fails, a retry safely skips `notifications` and completes `audit_logs`.
- **Dead-Letter Topics (DLT):** Transient consumer errors are retried with exponential backoff (`ExponentialBackOff`). Messages that still fail (such as malformed JSON) are routed by `DeadLetterPublishingRecoverer` to `seller.events.DLT` or `product.events.DLT` so one poison message never blocks the partition.
- **JWT Roles:** Public registration (`POST /api/v1/auth/register`) always assigns the `SELLER` role, while the initial `ADMIN` account is seeded from environment variables (`ADMIN_EMAIL`, `ADMIN_PASSWORD`). Both services validate the shared `JWT_SECRET` (with no hardcoded default) and enforce role-based access and per-seller product ownership.

---

## Testing & Coverage

Both services include unit tests and Testcontainers integration tests (MongoDB + Kafka). Ensure Docker and MongoDB (`rs0` on `localhost:27017` for context-load/security tests) are running, then run:

```bash
# catalog-service
cd catalog-service
./mvnw test

# notification-service
cd ../notification-service
./mvnw test
```

**Measured JaCoCo Coverage (`mvnw test`):**
- `catalog-service`: **75.72%** lines (`471/622`), **71.85%** instructions (`1899/2643`)
- `notification-service`: **64.73%** lines (`156/241`), **61.99%** instructions (`874/1410`)

---

## Troubleshooting

Real issues encountered while building and running SellerHub, along with their root causes and fixes:

1. **Docker engine not running during early Phase 1 checks**
   - *Root cause:* Docker Desktop's Linux engine pipe was unavailable on the local machine when starting `docker compose up -d`.
   - *Fix:* Used the local MongoDB Windows service on `localhost:27017` for Phase 1 API verification, and started Docker Desktop before Phase 3/4/5 container builds.
2. **CI failed because MongoDB was missing on the runner**
   - *Root cause:* `CatalogServiceApplicationTests` connects to `localhost:27017`, which was not running in the initial GitHub Actions workflow.
   - *Fix:* Added a `mongo:7` service container (and later `docker compose up -d mongodb --wait` for `rs0`) in `.github/workflows/ci.yml`.
3. **Testcontainers failed in CI with an old Docker API version**
   - *Root cause:* `docker-java` inside Testcontainers `1.20.6` defaulted to Docker API `1.32`, which the `ubuntu-latest` Docker daemon rejected (`Minimum supported API version is 1.40`).
   - *Fix:* Added `api.version=1.44` in `src/test/resources/docker-java.properties` for both services and set `DOCKER_API_VERSION: "1.44"` in `.github/workflows/ci.yml`.
4. **Testcontainers Kafka container timed out on startup**
   - *Root cause:* `apache/kafka:3.9.0` and `apache/kafka-native:3.8.0` timed out waiting for the Testcontainers log readiness probe in CI.
   - *Fix:* Switched `OutboxIntegrationTest` and `NotificationIntegrationTest` to `org.testcontainers.containers.KafkaContainer` with `confluentinc/cp-kafka:7.6.1`.
5. **Spring Data repository `@MockitoSpyBean` did not call the real method on retry**
   - *Root cause:* Spring Data `AuditLogRepository` is a JDK dynamic proxy, so `invocation.callRealMethod()` on a Mockito spy of the proxy failed to delegate to MongoDB during the retry test.
   - *Fix:* Extracted `AuditLogWriter` as a concrete `@Component` in `EventProcessingService.kt` and spied on `AuditLogWriter` in `NotificationIntegrationTest`.
6. **Transient CI failure downloading Maven Wrapper**
   - *Root cause:* A `push` CI run failed once with `wget: Failed to fetch ... apache-maven-3.10.2-bin.zip` due to a transient network error.
   - *Fix:* Re-running the failed GitHub Actions job (`gh run rerun <id> --failed`) resolved it and all checks passed.

---

## Roadmap (Planned, Not Built)

- **Elasticsearch Product Search:** Full-text search across `APPROVED` products (`GET /api/v1/products/search`), synced via `PRODUCT_STATUS_CHANGED` and `PRODUCT_INVENTORY_UPDATED` outbox events.
- **React (Vite) UI (`frontend/`):** Minimal web interface for seller onboarding, product catalog management, and admin approvals.
