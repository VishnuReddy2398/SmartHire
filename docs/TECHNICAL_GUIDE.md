# SmartHire AI — Complete Technical, Infrastructure, Communication & Deployment Guide

This document is the single end-to-end engineering reference for **SmartHire AI**: infrastructure topology, service communication (REST + Kafka + RabbitMQ + Redis + Elasticsearch), core feature flows, local execution setup, and production deployment requirements.

---

## 1. System Architecture & Infrastructure Topology

SmartHire AI is an event-driven recruitment platform built with an **Angular 17 SPA**, **Spring Cloud Gateway** edge router, **7 Spring Boot 3.2.5 (Java 17) domain microservices**, and an asynchronous messaging/search backbone.

![SmartHire AI System Architecture Topology](diagrams/architecture-topology.svg)

<details>
<summary>View Mermaid Topology Definition</summary>

```mermaid
flowchart TB
    Browser["Angular 17 SPA on Nginx :8080"]
    GW["api-gateway :8080 - JWT, Redis Rate Limit, Circuit Breaker"]

    Browser -->|"HTTP /api"| GW

    subgraph CoreServices["Microservices Layer"]
        AUTH["auth-service :8081"]
        JOB["job-service :8082"]
        CAND["candidate-service :8083"]
        PIPE["pipeline-service :8084"]
        NOTIF["notification-service :8085"]
        SEARCH["search-service :8086"]
        AI["ai-service :8087"]
    end

    GW -->|"/api/auth"| AUTH
    GW -->|"/api/jobs"| JOB
    GW -->|"/api/candidates"| CAND
    GW -->|"/api/applications"| PIPE
    GW -->|"/api/notifications"| NOTIF
    GW -->|"/api/search"| SEARCH
    GW -->|"/api/ai"| AI

    subgraph DataInfra["Data, Cache, Brokers and AI"]
        PG["PostgreSQL 16 :5432"]
        REDIS["Redis 7 :6379"]
        KAFKA["Apache Kafka 3.7 :9092"]
        RMQ["RabbitMQ 3.13 :5672"]
        ES["Elasticsearch 8.13 :9200"]
        VOL["Shared Resume Storage"]
        LLM["OpenRouter LLM API"]
        SMTP["SMTP Relay"]
    end

    AUTH --> PG
    AUTH --> REDIS
    GW --> REDIS

    JOB --> PG
    JOB --> KAFKA

    CAND --> PG
    CAND --> KAFKA
    CAND --> VOL

    PIPE --> PG
    PIPE --> KAFKA

    NOTIF --> PG
    NOTIF --> KAFKA
    NOTIF --> RMQ
    RMQ --> SMTP

    SEARCH --> KAFKA
    SEARCH --> ES

    AI --> KAFKA
    AI --> VOL
    AI --> LLM
    AI -->|"RestClient hydrate"| JOB
    AI -->|"RestClient hydrate"| CAND
    AI -->|"RestClient RAG search"| SEARCH
```

</details>

> **Note on Qdrant:** [docker-compose.yml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/docker-compose.yml#L365-L385) includes a Qdrant (`:6333/:6334`) container for optional local vector experimentation, while `ai-service` currently grounds candidate search against `search-service` (Elasticsearch) and does not depend on Qdrant at runtime.

---

## 2. Services, Ports, & Data Stores

### 2.1 Application Services

| Service | Port | Tech Stack | Primary Data Store | Sync Clients / Upstream |
|---|---|---|---|---|
| `frontend` | `8080` container (`80` Compose/Ingress) | Angular 17 + Nginx unprivileged (`nginxinc/nginx-unprivileged:1.25-alpine`) | Browser (`localStorage` JWT/refresh tokens) | Proxies `/api/*` -> `api-gateway:8080` |
| `api-gateway` | `8080` | Spring Cloud Gateway (WebFlux/Netty), OAuth2 Resource Server, Resilience4j | Redis (`blacklist:*`, rate-limiter buckets) | Routes to all 7 backend services |
| `auth-service` | `8081` | Spring Boot Web, Spring Security, JJWT 0.12.5, Flyway | PostgreSQL (`smarthire_auth`) + Redis (`login:attempts:*`, `blacklist:*`) | — |
| `job-service` | `8082` | Spring Boot Web, JPA, Flyway, Kafka Outbox (`OutboxPublisher`) | PostgreSQL (`smarthire_job`) | — |
| `candidate-service` | `8083` | Spring Boot Web, JPA, Flyway, Kafka Producer/Consumer | PostgreSQL (`smarthire_candidate`) + Shared Resume Storage | — |
| `pipeline-service` | `8084` | Spring Boot Web, JPA, Flyway, Saga + Inbox + Outbox (`PipelineOutboxPublisher`) | PostgreSQL (`smarthire_pipeline`) | — |
| `notification-service` | `8085` | Spring Boot Web, JPA, Flyway, Kafka Consumer, RabbitMQ AMQP, JavaMail | PostgreSQL (`smarthire_notification`) | RabbitMQ + SMTP Relay |
| `search-service` | `8086` | Spring Boot Web, Spring Data Elasticsearch, Kafka Consumer | Elasticsearch 8 (`smarthire_jobs`, `smarthire_candidates`) | — |
| `ai-service` | `8087` | Spring Boot Web, Spring AI OpenAI client, PDFBox, StAX OOXML, Tika, Kafka | Stateless + Shared Resume Storage (`RESUME_STORAGE_DIR`) | Multi-provider LLM (`OpenAI`, `Gemini`, `OpenRouter`, `Ollama/Local`) + REST calls to `job-service`, `candidate-service`, `search-service` |

### 2.2 Infrastructure Components

| Component | Compose Image | Internal Port | Host Port | Initialization / Purpose |
|---|---|---|---|---|
| PostgreSQL 16 | `postgres:16-alpine` | `5432` | `5432` | `init-postgres.sql` creates `smarthire_auth`, `smarthire_job`, `smarthire_candidate`, `smarthire_pipeline`, `smarthire_notification`, and `smarthire_search_meta`. Schema DDL is managed by Flyway (`V1__init_*.sql`, `V2__*`). |
| Redis 7 | `redis:7-alpine` | `6379` | `6379` | Gateway token bucket rate limiting (`auth`, `search`, `ai`), JWT logout blacklist (`blacklist:<jwt>`), and failed-login account lockout counters (`login:attempts:<email>`). |
| Apache Kafka 3.7 + Zookeeper | `bitnami/kafka:3.7` / `bitnami/zookeeper:3.9` | `29092` (`kafka`) | `9092` (host) / `2181` | `kafka-init` creates 6-partition event topics with `AUTO_CREATE_TOPICS_ENABLE=false` (`job.created`, `job.published`, `job.closed`, `candidate.resume.uploaded`, `ai.resume.parsed`, `application.created`, `application.shortlisted`, `application.rejected`, `application.hired`, `ai.match.completed`, plus `.DLT` topics). Note: `candidate.profile.updated` is configured in `candidate-service` and `search-service` — pre-create it in prod/custom brokers if auto-create is disabled. |
| Kafka UI | `provectuslabs/kafka-ui:v0.7.2` | `8080` | `8090` | Local topic & consumer inspection (`AUTH_TYPE=LOGIN_FORM`). |
| RabbitMQ 3.13 | `rabbitmq:3.13-management-alpine` | `5672` | `5672` / `15672` | Vhost `/smarthire`. Direct exchange `notification.direct`, DLX `notification.dlx`, queues `email.queue` (`routingKey: email.send`), `inapp.queue` (`routingKey: inapp.send`), and `notification.dlq`. |
| Elasticsearch 8.13 + Kibana | `elasticsearch:8.13.4` / `kibana:8.13.4` | `9200` / `5601` | `9200` / `5601` | `elasticsearch-init` creates `smarthire_jobs` (with `edge_ngram` autocomplete & skill analyzers) and `smarthire_candidates`. |

---

## 3. Service Communication Architecture

### 3.1 Edge Routing & Security Enforcement (`api-gateway` -> Services)
1. **Browser -> `api-gateway` (`:8080`)**:
   - Requests pass through `CorrelationIdFilter` (propagates/generates validated `X-Correlation-ID`), CORS check (`CORS_ALLOWED_ORIGINS`), and `GatewaySecurityConfig` (HS256 HMAC JWT validation on protected endpoints; `/api/auth/**`, `/api/jobs/**` `GET`, `/api/search/**`, `/actuator/health` are permitted as configured).
   - `JwtClaimsForwardingFilter` strips any client-injected `X-User-Id`, `X-User-Email`, `X-User-Role`, and `X-Company-Id` headers, checks Redis `blacklist:<token>` on authenticated requests (`401` if revoked), and forwards verified JWT claims as internal headers + the `Authorization: Bearer` header.
   - **Defense-in-depth at every downstream service**: Every microservice runs Spring Security OAuth2 Resource Server validation on the `Authorization` JWT (`JwtDecoder` requires `secret.length >= 32`) and binds user identity/role/email directly from `JwtAuthenticationToken` in `SecurityContextHolder` before falling back to headers (and Kubernetes `NetworkPolicy` isolates pods so internal services only accept traffic from `api-gateway`, `ai-service`, and Prometheus).
   - **Rate limits & Circuit Breaker** ([api-gateway/application.yml](file:///Users/vishnureddy/Documents/Ai/smarthire/api-gateway/src/main/resources/application.yml#L35-L113)):
     - `/api/auth/**`: `10 req/s` replenish, `20` burst (per IP)
     - `/api/search/**`: `50 req/s` replenish, `100` burst (per IP)
     - `/api/ai/**`: `10 req/s` replenish, `20` burst + Resilience4j `aiCircuitBreaker` (`failureRateThreshold: 50%`, `waitDurationInOpenState: 10s`, `timeoutDuration: 12s`, `fallbackUri: forward:/fallback/ai`)

### 3.2 Synchronous Service-to-Service HTTP (`RestClient`)
All internal REST calls use bounded timeouts (`2s` connect, `3s` read):
- **`ai-service` (`ApplicationCreatedKafkaConsumer`) -> `job-service`** (`JOB_SERVICE_URL/api/jobs/{jobId}`): Hydrates job title, description, and required skills when scoring an application if omitted from the Kafka payload.
- **`ai-service` (`ApplicationCreatedKafkaConsumer`) -> `candidate-service`** (`CANDIDATE_SERVICE_URL/api/candidates/by-user/{candidateId}`): Hydrates candidate summary, experience years, and skills for AI scoring.
- **`ai-service` (`RecruiterAgent`) -> `search-service`** (`SEARCH_SERVICE_URL/api/search/candidates`): Executes RAG grounding queries (forwarding the recruiter's `Authorization` Bearer token) so LLM responses cite real indexed candidates rather than hallucinated profiles.

### 3.3 Asynchronous Event Contracts (Kafka & RabbitMQ)

| Channel | Producer | Consumer(s) | Event / Topic | Reliability Mechanism |
|---|---|---|---|---|
| Kafka | `job-service` (`OutboxPublisher`) | `search-service` (`JobEventIndexerConsumer`) | `job.created`, `job.published`, `job.closed` | PostgreSQL `outbox_events` table polled every `1000ms` (batch `100`, fail-fast `break` on broker outage) |
| Kafka | `candidate-service` | `ai-service` (`ResumeUploadKafkaConsumer`) | `candidate.resume.uploaded` | Emitted on `POST /api/candidates/resume/upload` after writing validated file to `RESUME_STORAGE_DIR` |
| Kafka | `ai-service` | `candidate-service` | `ai.resume.parsed` | Updates `CandidateProfile` headline, summary, skills, experienceYears (bounded/clamped) |
| Kafka | `candidate-service` | `search-service` (`CandidateEventIndexerConsumer`) | `candidate.profile.updated` | Syncs candidate documents to Elasticsearch `smarthire_candidates` |
| Kafka | `pipeline-service` (`PipelineOutboxPublisher`) | `ai-service` (`ApplicationCreatedKafkaConsumer`), `notification-service` | `application.created`, `application.shortlisted`, `application.rejected`, `application.hired` | Transactional PostgreSQL `outbox_events` relayed every `1000ms` (with `candidateEmail` included) |
| Kafka | `ai-service` | `pipeline-service` (`PipelineSagaService`) | `ai.match.completed` | Idempotent `inbox_events` table (`messageId` uniqueness) prevents duplicate Saga transitions |
| RabbitMQ | `notification-service` (`NotificationService`) | `notification-service` (`EmailNotificationConsumer`) | `notification.direct` -> `email.queue` (DLX -> `notification.dlq`) | Competing consumers (`concurrency: 3-10`, `prefetch: 25`), `default-requeue-rejected: false` routes failed SMTP sends to `notification.dlq` |

---

## 4. Core End-to-End Feature Flows

### Flow A: Authentication, Lockout & Refresh Token Rotation
1. **Register / Login (`POST /api/auth/register`, `/api/auth/login`)**:
   - Passwords hashed with BCrypt; login checks Redis `login:attempts:<email>` (locks for 15 min after max failed attempts and restores TTL cleanly on Redis restarts).
   - `JwtTokenProvider` issues a short-lived HS256 JWT (with `sub`, `role`, `email`, `jti`, `iss`) + persistent `RefreshToken` (`refresh_tokens` table).
   - Audits every login attempt (`LoginAudit`).
2. **Refresh Token Rotation (`POST /api/auth/refresh`) & Frontend Interceptor**:
   - Angular [auth.interceptor.ts](file:///Users/vishnureddy/Documents/Ai/smarthire/frontend/src/app/core/interceptors/auth.interceptor.ts) handles `401` responses with single-flight `BehaviorSubject` locking so concurrent API calls share one refresh request instead of racing.
   - If an already-revoked refresh token is replayed, [AuthService.java](file:///Users/vishnureddy/Documents/Ai/smarthire/auth-service/src/main/java/com/smarthire/auth/service/AuthService.java) triggers `revokeAllByUserId(userId)` (with `noRollbackFor = IllegalArgumentException.class` so the revocation persists even as `400/401` is returned).
3. **Logout (`POST /api/auth/logout`)**:
   - Adds JWT to Redis `blacklist:<token>` with remaining TTL and revokes all user refresh tokens.

### Flow B: Resume Upload, Parsing & Search Indexing

![Resume Upload and Parsing Flow](diagrams/resume-parsing-flow.svg)

<details>
<summary>View Mermaid Sequence</summary>

```mermaid
sequenceDiagram
    participant U as "Candidate Browser"
    participant C as "candidate-service 8083"
    participant FS as "Shared Resume Volume"
    participant K as "Kafka"
    participant AI as "ai-service 8087"
    participant S as "search-service 8086"

    U->>C: POST /api/candidates/resume/upload
    C->>C: Validate extension, 10MB max, magic bytes
    C->>FS: Save under canonical user upload root
    C->>K: Publish candidate.resume.uploaded
    K->>AI: Consume candidate.resume.uploaded
    AI->>FS: Read canonical fileKey inside upload root
    AI->>AI: Extract text via PDFBox or StAX DOCX + OpenRouter
    AI->>K: Publish ai.resume.parsed
    K->>C: Enrich CandidateProfile skills and headline
    C->>K: Publish candidate.profile.updated
    K->>S: Index into Elasticsearch smarthire_candidates
```

</details>

### Flow C: Job Posting & CQRS Search Indexing
1. Recruiter calls `POST /api/jobs` -> `job-service` saves `Job` + transactional `OutboxEvent(job.created)`.
2. Recruiter calls `PUT /api/jobs/{id}/publish` -> updates status to `ACTIVE` + saves `OutboxEvent(job.published)`. Only job owners or `ADMIN` can read `DRAFT` or `CLOSED` jobs; `GET /api/jobs` serves public `ACTIVE` postings.
3. `OutboxPublisher` polls pending outbox rows every 1s -> sends to Kafka -> `search-service` updates Elasticsearch `smarthire_jobs` (and removes on `job.closed`).

### Flow D: Application Submission, AI Matching Saga & Notifications

![Application Saga and Notification Flow](diagrams/application-saga-flow.svg)

<details>
<summary>View Mermaid Sequence</summary>

```mermaid
sequenceDiagram
    participant U as "Candidate Browser"
    participant P as "pipeline-service 8084"
    participant K as "Kafka"
    participant AI as "ai-service 8087"
    participant N as "notification-service 8085"
    participant R as "RabbitMQ and SMTP"

    U->>P: POST /api/applications/apply
    P->>P: TX Save Application and OutboxEvent
    P-->>K: PipelineOutboxPublisher relays application.created
    K->>N: Create IN_APP Notification and queue email
    K->>AI: Consume application.created
    AI->>AI: RestClient hydrate Job and Candidate, score 0-100
    AI->>K: Publish ai.match.completed
    K->>P: PipelineSagaService deduplicates via inbox_events
    alt score >= 75
        P->>P: Move to SHORTLISTED + write OutboxEvent
    else score < 25
        P->>P: Move to REJECTED + write OutboxEvent
    end
    P-->>K: Relay shortlisted or rejected event
    K->>N: Save IN_APP Notification and push to email.queue
    N->>R: EmailNotificationConsumer sends SMTP or routes to DLQ
```

</details>

---

## 5. How to Run Locally

### Prerequisites
- **Java 17+**, **Maven** (`./mvnw` wrapper included), **Docker & Docker Compose**, **Node.js 18+/20+ & npm**
- **AI Key**: An OpenRouter API key from [openrouter.ai](https://openrouter.ai/) (`OPENROUTER_API_KEY`) for real LLM calls (services gracefully degrade / use heuristic fallbacks when the external LLM is unreachable, though real parsing/chat requires a key).

### Step 1: Configure Local Environment File
Copy the template and set your keys before starting containers:
```bash
cd /Users/vishnureddy/Documents/Ai/smarthire/infrastructure
cp docker/.env.example docker/.env
```
Edit `infrastructure/docker/.env` if you want real external integrations:
- `OPENROUTER_API_KEY` — OpenRouter API key (for `ai-service`)
- `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD` — optional SMTP server for email testing

---

### Mode A: Hybrid Development (Recommended for Fast Code/Test Iteration)
Runs Postgres, Redis, Kafka, RabbitMQ, Elasticsearch, Kibana, and Qdrant in Docker, while you run Spring Boot services + Angular on your host.

1. **Start infrastructure containers**:
   ```bash
   cd /Users/vishnureddy/Documents/Ai/smarthire/infrastructure
   docker compose --env-file docker/.env up -d
   docker compose ps   # wait for postgres, redis, kafka, rabbitmq, elasticsearch healthy
   ```
   > **Important if running host Spring Boot against Elasticsearch/Kafka**: `docker-compose.yml` creates all Postgres DBs, RabbitMQ definitions, Elasticsearch indexes, and main Kafka topics automatically. If you test candidate profile sync locally against Kafka with `AUTO_CREATE_TOPICS_ENABLE=false`, also create `candidate.profile.updated`:
   > ```bash
   > docker exec smarthire-kafka kafka-topics.sh --bootstrap-server kafka:29092 --create --if-not-exists --topic candidate.profile.updated --partitions 6 --replication-factor 1
   > ```

2. **Compile & run the 8 backend services** (defaults in each `application.yml` already point to `localhost:5432`, `localhost:6379`, `localhost:9092`, `localhost:5672`, `localhost:9200` and dev `JWT_SECRET`):
   ```bash
   cd /Users/vishnureddy/Documents/Ai/smarthire
   ./mvnw test-compile -DskipTests
   ```
   Start each service in separate terminals:
   ```bash
   ./mvnw -pl api-gateway spring-boot:run
   ./mvnw -pl auth-service spring-boot:run
   ./mvnw -pl job-service spring-boot:run
   ./mvnw -pl candidate-service spring-boot:run
   ./mvnw -pl pipeline-service spring-boot:run
   ./mvnw -pl notification-service spring-boot:run
   ./mvnw -pl search-service spring-boot:run
   OPENROUTER_API_KEY="sk-or-..." ./mvnw -pl ai-service spring-boot:run
   ```
   > `candidate-service` and `ai-service` share files locally via `${java.io.tmpdir}/smarthire-uploads` by default unless `RESUME_STORAGE_DIR` is set.

3. **Start Angular 17 Frontend (`http://localhost:4200`)**:
   [proxy.conf.json](file:///Users/vishnureddy/Documents/Ai/smarthire/frontend/src/proxy.conf.json) forwards `/api` -> `http://localhost:8080`:
   ```bash
   cd /Users/vishnureddy/Documents/Ai/smarthire/frontend
   npm install
   npm start
   ```

4. **Local Tools & Verification**:
   - Web App: `http://localhost:4200`
   - API Gateway: `http://localhost:8080`
   - Kafka UI: `http://localhost:8090` (`admin` / `KAFKA_UI_PASSWORD` from `.env`)
   - RabbitMQ UI: `http://localhost:15672` (`smarthire` / `RABBITMQ_PASSWORD`)
   - Kibana: `http://localhost:5601`
   - Run full automated unit/JPA suite + JaCoCo report:
     ```bash
     cd /Users/vishnureddy/Documents/Ai/smarthire
     ./mvnw clean test jacoco:report -B
     ```

---

### Mode B: Full Containerized Stack via Docker Compose
Builds and runs all 8 Java microservices, Angular + Nginx frontend (`http://localhost:80`), and all infrastructure containers together:
```bash
cd /Users/vishnureddy/Documents/Ai/smarthire/infrastructure
OPENROUTER_API_KEY="sk-or-..." docker compose --env-file docker/.env --profile app up -d --build
```
- Frontend Nginx serves on `http://localhost:80` and proxies `/api/` -> `http://api-gateway:8080/api/`.
- Shared resume uploads persist across `candidate-service` and `ai-service` via the Docker `resume_uploads` volume mounted at `/var/smarthire/uploads`.

---

## 6. Production Deployment Architecture & Checklist

### 6.1 Cloud Infrastructure (`infrastructure/terraform`)
[main.tf](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/terraform/main.tf) provisions an AWS topology in `eu-central-1` (configurable in [variables.tf](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/terraform/variables.tf)):
- **VPC + HA Networking**: `10.0.0.0/16` across 2 Availability Zones, 2 public + 2 private subnets, IGW, and 2 AZ-isolated NAT Gateways.
- **EKS Cluster (`1.29`)**: Worker nodes in private subnets (`desired=3`, `min=2`, `max=10`), public control-plane endpoint disabled when `environment=prod`, KMS envelope encryption (`aws_kms_key.eks_secrets`) for Kubernetes `Secrets`.
- **Amazon RDS PostgreSQL (`16.1`)**: Multi-AZ, KMS-encrypted storage, 7-day automated backups, `deletion_protection=true` in `prod`, restricted to EKS private subnet CIDRs.
- **Amazon ElastiCache Redis (`7.x`)**: Multi-AZ replication group with automatic failover, at-rest encryption, and in-transit TLS (`transit_encryption_enabled = true`).
- **Amazon S3**: Encrypted private bucket (`smarthire-candidate-resumes-{env}`) with all public access blocked. *(Note: the EKS Kubernetes manifests currently mount a shared RWX PVC for resume files; S3 SDK upload/download wiring is not implemented in `candidate-service` / `ai-service` yet.)*

### 6.2 Production Spring Profiles & Kubernetes Helm Chart
When `SPRING_PROFILES_ACTIVE=prod` is active (default in Helm [configmap.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/templates/configmap.yaml)), **all 8 microservices load `application-prod.yml` and fail fast on startup** if required secrets are missing:

| Required Secret (`smarthire-secrets`) | Services Using It | Mandatory Requirements / Notes |
|---|---|---|
| `JWT_SECRET` | All 8 services | Must be `>= 32` characters (`256-bit+`). |
| `POSTGRES_PASSWORD` | `auth`, `job`, `candidate`, `pipeline`, `notification`, `db-init-job` | Matches managed RDS password (`TF_VAR_db_password`). Also provision the 5 DBs (enable `dependencies.postgresInit.enabled=true` in Helm if running first-time setup). |
| `REDIS_PASSWORD` | `api-gateway`, `auth-service` | Redis AUTH password / ElastiCache token. |
| `RABBITMQ_PASSWORD` | `notification-service` | Password for `RABBITMQ_USERNAME` (`smarthire`) on vhost `/smarthire`. |
| `OPENAI_API_KEY` / `GEMINI_API_KEY` / `OPENROUTER_API_KEY` | `ai-service` | Supply **any one** API key (`AI_PROVIDER=auto` selects OpenAI -> Gemini -> OpenRouter automatically), or configure `OLLAMA_BASE_URL` / `LOCAL_LLM_BASE_URL` for a local LLM. `prod` enforces at least one configured provider on startup. |
| `MAIL_USERNAME` & `MAIL_PASSWORD` | `notification-service` | SMTP relay credentials (plus non-secret `MAIL_HOST`, `MAIL_PORT=587`, `MAIL_SMTP_AUTH=true`, `MAIL_SMTP_STARTTLS=true`). |
| `smarthire-tls-cert` | Kubernetes Ingress | `kubernetes.io/tls` secret for `global.domain` (`smarthire.ai`). |

Key Helm manifests in [infrastructure/kubernetes/helm/smarthire](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire):
- [values.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/values.yaml): ConfigMap settings (`config.*`), resource requests/limits, replica counts, HPA, TLS, and StorageClass (`persistence.storageClassName`).
- [deployments.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/templates/deployments.yaml): Least-privilege `secretKeyRef` injection per service, Prometheus annotations, startup/readiness/liveness probes, non-root `securityContext`, and `ReadWriteMany` PVC mounts on `candidate-service` and `ai-service`.
- [networkpolicy.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/templates/networkpolicy.yaml): Restricts internal service ingress so browsers only hit `frontend` / `api-gateway`.

### 6.3 Production Readiness Status (Current Snapshot)
- **Verified in Repository (`main @ 9668732`)**:
  - `190` unit & H2 JPA integration tests pass (`0` failures, `0` skipped) via `./mvnw clean test jacoco:report -B`.
  - All 8 services exceed **80% JaCoCo line and instruction coverage** (`80.4%`–`95.1%` instruction, `81.8%`–`94.4%` line).
  - Angular 17 production bundle builds cleanly (`ng build --configuration production`).
  - Helm chart passes `helm lint` and `helm template` with `0` failures.
- **Must Complete Before Live Production Cutover**:
  1. Replace placeholder values in `values.yaml` / `smarthire-secrets` via External Secrets Manager, provision `smarthire-tls-cert`, configure a real `ReadWriteMany` StorageClass (e.g., EFS), and point `config.*` hosts to managed Kafka/RabbitMQ/Elasticsearch/RDS/ElastiCache endpoints (including TLS flags for ElastiCache/RDS where enforced).
  2. Build and push all 9 Docker images (`ci-cd.yml` currently sets `push: false`), run `./mvnw clean verify --batch-mode` outside sandbox restrictions to verify JAR packaging + `jacoco:check`, and run `terraform validate && terraform plan` against AWS credentials.
  3. Execute full end-to-end staging tests against real Postgres Flyway migrations, Kafka, RabbitMQ, Redis, Elasticsearch, SMTP, and OpenRouter, followed by load testing (`k6` / `JMeter`).
