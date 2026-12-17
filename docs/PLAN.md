# SellerHub — Architecture & Implementation Plan (Phase 0)

## 1. System Overview

**SellerHub** is an event-driven marketplace seller onboarding and product catalog platform built with two Spring Boot 3 microservices:

1. **`catalog-service` (Java 17)**: Manages user accounts, seller onboarding/approvals, and the product catalog & lifecycle (`DRAFT -> SUBMITTED -> APPROVED | REJECTED`). Uses a **Transactional Outbox** in MongoDB (replica set) to reliably publish domain events to Apache Kafka, and syncs approved products (including price/stock updates) to Elasticsearch (Phase 9).
2. **`notification-service` (Kotlin + Spring Boot 3)**: Consumes Kafka events, enforces per-collection idempotency, retries transient failures, routes poison messages to Dead-Letter Topics (DLT), persists notification and audit records in MongoDB, and exposes `ADMIN`-only JWT-protected query endpoints.

---

## 2. Agile Workflow

- **User Stories as GitHub Issues**: Each phase and major feature is tracked as a GitHub Issue with acceptance criteria.
- **Branching & PRs**: Work on one feature branch per phase (e.g., `feat/phase-1-catalog-apis`), open a Pull Request against `main`, verify CI passes from Phase 1 onward, and merge before starting the next phase.

---

## 3. Folder Structure

```text
SellerHub/
├── .github/
│   └── workflows/
│       └── ci.yml                      # Basic build & test in Phase 1, extended in Phase 6
├── docs/
│   └── PLAN.md                         # Architecture, models, APIs, event schemas
├── catalog-service/                    # Java 17 + Spring Boot 3 + Maven (with mvnw)
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│       ├── main/
│       │   ├── java/com/sellerhub/catalog/
│       │   │   ├── CatalogServiceApplication.java
│       │   │   ├── config/             # Security, Mongo (transactions), Kafka, ES, OpenAPI, AdminSeeder
│       │   │   ├── controller/         # REST controllers (Auth, Seller, Product, Admin, Search)
│       │   │   ├── dto/                # Request & Response records/classes
│       │   │   ├── entity/             # MongoDB @Document models (incl. OutboxEvent) & enums
│       │   │   ├── event/              # Kafka event DTOs & Outbox poller/publisher
│       │   │   ├── exception/          # Custom exceptions & GlobalExceptionHandler
│       │   │   ├── repository/         # Spring Data MongoDB & Elasticsearch repositories
│       │   │   ├── security/           # JWT filter, token provider, UserDetailsService
│       │   │   └── service/            # Business logic & state transitions
│       │   └── resources/
│       │       └── application.yml
│       └── test/
│           └── java/com/sellerhub/catalog/
│               ├── unit/               # JUnit 5 + Mockito unit tests
│               └── integration/        # Testcontainers (MongoDB replica set + Kafka) tests
├── notification-service/               # Kotlin + Spring Boot 3 + Maven
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│       ├── main/
│       │   ├── kotlin/com/sellerhub/notification/
│       │   │   ├── NotificationServiceApplication.kt
│       │   │   ├── config/             # Security (JWT ADMIN), Kafka consumer, retry/DLT, OpenAPI
│       │   │   ├── consumer/           # Kafka listeners
│       │   │   ├── controller/         # ADMIN-only Notification & Audit endpoints
│       │   │   ├── entity/             # Notification & AuditLog @Document models
│       │   │   ├── event/              # Event payload data classes
│       │   │   ├── repository/         # Spring Data MongoDB repositories
│       │   │   └── service/            # Per-collection idempotent event processing
│       │   └── resources/
│       │       └── application.yml
│       └── test/
│           └── kotlin/com/sellerhub/notification/
│               ├── unit/
│               └── integration/
├── k8s/                                # Kubernetes manifests for local kind cluster (Phase 8)
├── monitoring/
│   ├── prometheus/
│   │   └── prometheus.yml              # Scrape config for both services
│   └── grafana/
│       └── provisioning/               # Datasource + SellerHub dashboard JSON
├── frontend/                           # Minimal React (Vite) UI (Phase 10)
├── docker-compose.yml                  # Minimal MongoDB in Phase 1, Kafka in Phase 3, full stack in Phase 5
├── .env.example                        # Environment variable template (no secrets)
├── .gitignore
└── README.md                           # Architecture, setup, APIs, design decisions, troubleshooting
```

---

## 4. Data Models (MongoDB)

### 4.1 `catalog-service` Collections

#### `users` (added in Phase 2)
| Field | Type | Notes |
|---|---|---|
| `id` | `String` | MongoDB ObjectId |
| `email` | `String` | Unique index, lowercase |
| `passwordHash` | `String` | BCrypt hash |
| `fullName` | `String` | User's display name |
| `role` | `Enum` | `SELLER`, `ADMIN` (public registration creates `SELLER` only; first `ADMIN` seeded from env vars) |
| `createdAt` | `Instant` | Auto-populated |
| `updatedAt` | `Instant` | Auto-populated |

#### `sellers`
| Field | Type | Notes |
|---|---|---|
| `id` | `String` | MongoDB ObjectId |
| `userId` | `String` | Unique index (1:1 with `users.id`) |
| `businessName` | `String` | Store / business name |
| `description` | `String` | Business summary |
| `contactEmail` | `String` | Business contact email |
| `status` | `Enum` | `PENDING`, `APPROVED`, `REJECTED` |
| `rejectionReason` | `String` | Nullable; set when `REJECTED` |
| `reviewedBy` | `String` | Admin `userId` (nullable) |
| `reviewedAt` | `Instant` | Nullable |
| `createdAt` | `Instant` | Auto-populated |
| `updatedAt` | `Instant` | Auto-populated |

**Indexes (`sellers`)**:
- Unique index on `userId`
- Index on `status` (admin filtering of `PENDING` sellers)

#### `products`
| Field | Type | Notes |
|---|---|---|
| `id` | `String` | MongoDB ObjectId |
| `sellerId` | `String` | References `sellers.id` |
| `name` | `String` | Product title |
| `description` | `String` | Product details |
| `category` | `String` | e.g., `ELECTRONICS`, `BOOKS`, `APPAREL` |
| `price` | `BigDecimal` | Stored as Decimal128 in MongoDB |
| `sku` | `String` | Seller-scoped SKU |
| `stockQuantity` | `Integer` | Non-negative integer |
| `status` | `Enum` | `DRAFT`, `SUBMITTED`, `APPROVED`, `REJECTED` |
| `rejectionReason` | `String` | Nullable; set when `REJECTED` |
| `reviewedBy` | `String` | Admin `userId` (nullable) |
| `reviewedAt` | `Instant` | Nullable |
| `createdAt` | `Instant` | Auto-populated |
| `updatedAt` | `Instant` | Auto-populated |

**Indexes (`products`)**:
- Compound unique index on `(sellerId, sku)` — prevents duplicate SKUs per seller
- Compound index on `(sellerId, status)` — fast seller product listing by status
- Compound index on `(status, category)` — fast admin queue & category filtering

#### `outbox_events` (Transactional Outbox — Phase 3)
| Field | Type | Notes |
|---|---|---|
| `id` | `String` | MongoDB ObjectId |
| `eventId` | `String` | Unique UUID for downstream idempotency |
| `topic` | `String` | Target Kafka topic (`seller.events` or `product.events`) |
| `partitionKey` | `String` | Kafka message key (`sellerId` or `productId`) |
| `eventType` | `String` | `SELLER_APPROVED`, `PRODUCT_STATUS_CHANGED`, `PRODUCT_INVENTORY_UPDATED` |
| `payload` | `String` | Serialized JSON event |
| `status` | `Enum` | `PENDING`, `SENT`, `FAILED` |
| `retryCount` | `Integer` | Number of publish attempts |
| `createdAt` | `Instant` | Creation timestamp |
| `sentAt` | `Instant` | Nullable; set when published to Kafka |

**Indexes (`outbox_events`)**:
- Compound index on `(status, createdAt)` — efficient polling of `PENDING` events in order

---

### 4.2 `notification-service` Collections

#### `notifications`
| Field | Type | Notes |
|---|---|---|
| `id` | `String` | MongoDB ObjectId |
| `eventId` | `String` | **Unique index** (independent idempotency for notifications) |
| `eventType` | `String` | e.g., `SELLER_APPROVED`, `PRODUCT_STATUS_CHANGED` |
| `recipientId` | `String` | `sellerId` |
| `recipientEmail` | `String` | Seller contact email (when available) |
| `subject` | `String` | Notification title |
| `message` | `String` | Human-readable summary |
| `status` | `Enum` | `RECORDED`, `FAILED` |
| `createdAt` | `Instant` | Processing timestamp |

#### `audit_logs`
| Field | Type | Notes |
|---|---|---|
| `id` | `String` | MongoDB ObjectId |
| `eventId` | `String` | **Unique index** (independent idempotency for audit logs) |
| `eventType` | `String` | Event name |
| `entityType` | `String` | `SELLER` or `PRODUCT` |
| `entityId` | `String` | `sellerId` or `productId` |
| `actorId` | `String` | Who triggered the change |
| `details` | `Map<String, Any>` | Event snapshot (statuses, reason, etc.) |
| `occurredAt` | `Instant` | Timestamp from producer |
| `processedAt` | `Instant` | Timestamp when consumer stored it |

---

## 5. Key Reliability & Security Design Decisions

### 5.1 Transactional Outbox (MongoDB Replica Set)
Writing to MongoDB and then immediately calling `kafkaTemplate.send()` is a **dual-write problem**: if MongoDB commits and Kafka fails (or the service crashes), the event is permanently lost.
- **Solution**: `catalog-service` runs MongoDB as a **replica set** (`rs0`) so multi-document ACID transactions are supported. Inside a single `@Transactional` block, the service saves the domain change (`sellers` or `products`) **and** inserts an `OutboxEvent` (`PENDING`) into `outbox_events`.
- A `@Scheduled` outbox poller reads `PENDING` records, publishes them to Kafka, and marks them `SENT`. Because Kafka publishing is decoupled from the HTTP transaction, events are never lost even if Kafka is temporarily unavailable.

### 5.2 Per-Collection Idempotency in `notification-service`
Processing an event writes to two separate collections: `notifications` and `audit_logs`. If `notifications` succeeds and `audit_logs` fails (e.g., transient MongoDB timeout), a naive single `processed_events` check would skip the retry as a duplicate and leave `audit_logs` missing.
- **Solution**: Both `notifications` and `audit_logs` have their own **unique index on `eventId`**. On event consumption, each write is executed independently and catches `DuplicateKeyException` as a safe no-op. If the second write fails, the Kafka retry re-runs both steps: the first write is safely skipped via `DuplicateKeyException`, and the second write completes cleanly.

### 5.3 Role & Admin Seeding
- `POST /api/v1/auth/register` **always** assigns `Role.SELLER`. Public callers cannot self-register as `ADMIN`.
- On startup, an `AdminSeeder` (`CommandLineRunner`) checks for an admin user and creates the initial `ADMIN` from environment variables (`ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_FULL_NAME`), keeping credentials out of source code.
- `notification-service` validates the shared JWT signature/secret and restricts `GET /api/v1/notifications` and `GET /api/v1/audit-logs` to `ADMIN` only.

### 5.4 Keeping Elasticsearch Synchronized
- When an `APPROVED` product's price or stock is updated via `PATCH /api/v1/products/{id}/inventory`, `catalog-service` also writes a `ProductInventoryUpdatedEvent` to `outbox_events` in the same transaction.
- The Elasticsearch indexer (Phase 9) consumes both `ProductStatusChangedEvent` (`APPROVED` / `REJECTED`) and `ProductInventoryUpdatedEvent` so search results never serve stale prices or stock.

---

## 6. REST API List

### 6.1 `catalog-service` (Port `8081`)

#### Authentication (Phase 2)
| Method | Endpoint | Access | Description |
|---|---|---|---|
| `POST` | `/api/v1/auth/register` | Public | Register a new `SELLER` user only |
| `POST` | `/api/v1/auth/login` | Public | Authenticate & return JWT access token |

#### Seller Onboarding
| Method | Endpoint | Access | Description |
|---|---|---|---|
| `POST` | `/api/v1/sellers` | `SELLER` | Create seller profile (`PENDING`) |
| `GET` | `/api/v1/sellers/me` | `SELLER` | Get authenticated seller's profile |
| `GET` | `/api/v1/admin/sellers` | `ADMIN` | List sellers (paginated, filter by `status`) |
| `GET` | `/api/v1/admin/sellers/{id}` | `ADMIN` | Get seller by ID |
| `PATCH` | `/api/v1/admin/sellers/{id}/approve` | `ADMIN` | Approve seller (`PENDING -> APPROVED`) + outbox event |
| `PATCH` | `/api/v1/admin/sellers/{id}/reject` | `ADMIN` | Reject seller (`PENDING -> REJECTED`) with reason |

#### Product Catalog & Lifecycle
| Method | Endpoint | Access | Description |
|---|---|---|---|
| `POST` | `/api/v1/products` | `SELLER` (Approved) | Create product (`DRAFT`) |
| `PUT` | `/api/v1/products/{id}` | `SELLER` (Owner) | Update catalog details (`DRAFT` or `REJECTED` only) |
| `PATCH` | `/api/v1/products/{id}/inventory` | `SELLER` (Owner) | Update `price` and/or `stockQuantity` on `APPROVED` products without re-approval + outbox event |
| `GET` | `/api/v1/products` | `SELLER` (Approved) | List/search own products (`page`, `size`, `status`, `category`, `q`) |
| `GET` | `/api/v1/products/{id}` | `SELLER` (Owner) / `ADMIN` | Get product details |
| `PATCH` | `/api/v1/products/{id}/submit` | `SELLER` (Owner) | Submit product (`DRAFT`/`REJECTED -> SUBMITTED`) + outbox event |
| `GET` | `/api/v1/admin/products` | `ADMIN` | List products (paginated, filter by `status`, `sellerId`, `category`) |
| `PATCH` | `/api/v1/admin/products/{id}/approve` | `ADMIN` | Approve product (`SUBMITTED -> APPROVED`) + outbox event |
| `PATCH` | `/api/v1/admin/products/{id}/reject` | `ADMIN` | Reject product (`SUBMITTED -> REJECTED`) + outbox event |
| `GET` | `/api/v1/products/search` | Public / Authenticated | Full-text search across `APPROVED` products via Elasticsearch (Phase 9) |

### 6.2 `notification-service` (Port `8082`, Kotlin)
| Method | Endpoint | Access | Description |
|---|---|---|---|
| `GET` | `/api/v1/notifications` | `ADMIN` (JWT) | List notifications (paginated, filter by `recipientId`, `eventType`) |
| `GET` | `/api/v1/audit-logs` | `ADMIN` (JWT) | List audit logs (paginated, filter by `entityType`, `entityId`) |

### 6.3 Operational & Documentation Endpoints (Both Services)
- `GET /actuator/health` — Liveness & readiness health check
- `GET /actuator/prometheus` — Micrometer metrics in Prometheus format
- `GET /swagger-ui.html` / `GET /v3/api-docs` — OpenAPI 3 documentation

---

## 7. Kafka Event Schemas

### 7.1 Topics
- `seller.events` (Dead-letter topic: `seller.events.DLT`)
- `product.events` (Dead-letter topic: `product.events.DLT`)

### 7.2 `SellerApprovedEvent` (Topic: `seller.events`, Key: `sellerId`)
```json
{
  "eventId": "550e8400-e29b-41d4-a716-446655440000",
  "eventType": "SELLER_APPROVED",
  "version": "1.0",
  "occurredAt": "2026-12-18T00:00:00Z",
  "sellerId": "6761a1b2c3d4e5f678901234",
  "userId": "6761a1b2c3d4e5f678901230",
  "businessName": "TechCraft Supplies",
  "contactEmail": "contact@techcraft.example",
  "approvedBy": "admin-user-id"
}
```

### 7.3 `ProductStatusChangedEvent` (Topic: `product.events`, Key: `productId`)
```json
{
  "eventId": "770e8400-e29b-41d4-a716-446655440001",
  "eventType": "PRODUCT_STATUS_CHANGED",
  "version": "1.0",
  "occurredAt": "2026-12-18T00:05:00Z",
  "productId": "6761a9b8c7d6e5f432109876",
  "sellerId": "6761a1b2c3d4e5f678901234",
  "productName": "Mechanical Keyboard",
  "previousStatus": "SUBMITTED",
  "newStatus": "APPROVED",
  "changedBy": "admin-user-id",
  "reason": null
}
```

### 7.4 `ProductInventoryUpdatedEvent` (Topic: `product.events`, Key: `productId`)
```json
{
  "eventId": "880e8400-e29b-41d4-a716-446655440002",
  "eventType": "PRODUCT_INVENTORY_UPDATED",
  "version": "1.0",
  "occurredAt": "2026-12-18T00:10:00Z",
  "productId": "6761a9b8c7d6e5f432109876",
  "sellerId": "6761a1b2c3d4e5f678901234",
  "price": 129.99,
  "stockQuantity": 42,
  "updatedBy": "seller-user-id"
}
```

---

## 8. Build Phases (1 Branch & PR per Phase)
- **Phase 0**: Architecture & plan (`docs/PLAN.md`)
- **Phase 1**: `catalog-service` APIs with MongoDB & indexes, minimal `docker-compose.yml` (MongoDB), and basic GitHub Actions CI (`ci.yml`)
- **Phase 2**: JWT authentication, `SELLER`/`ADMIN` roles (seller-only registration, env-seeded admin), validation, global error handling
- **Phase 3**: Add Kafka to `docker-compose.yml` (plus MongoDB `rs0` replica set), Transactional Outbox + Kafka producer, Kotlin `notification-service` consumer with per-collection idempotency, retries, DLT, and `ADMIN`-only JWT endpoints
- **Phase 4**: Unit tests (JUnit 5 + Mockito) & integration tests (Testcontainers with MongoDB replica set + Kafka)
- **Phase 5**: Complete Docker Compose for the entire stack (MongoDB `rs0`, Kafka, services, Prometheus, Grafana)
- **Phase 6**: Extend GitHub Actions CI pipeline (multi-service build, integration tests, Docker build checks)
- **Phase 7**: Actuator health checks, Prometheus metrics, Grafana dashboard
- **Phase 8**: Kubernetes manifests & local `kind` cluster deployment
- **Phase 9**: Elasticsearch product search for `APPROVED` products (synced via outbox events including `PRODUCT_INVENTORY_UPDATED`)
- **Phase 10**: Minimal React (Vite) UI
- **Phase 11**: Final `README.md` with architecture diagram, setup steps, API examples, design decisions, and a **Troubleshooting** section (real bugs, root causes, and fixes)
