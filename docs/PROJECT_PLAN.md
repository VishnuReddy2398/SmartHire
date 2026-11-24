# SmartHire AI — Project Plan

> **Version**: 1.0  
> **Last Updated**: 2026-11-24  
> **Status**: Active Development

---

## Table of Contents

1. [Project Overview](#1-project-overview)
2. [Phase 1 — Foundation](#2-phase-1--foundation)
3. [Phase 2 — Messaging & Search](#3-phase-2--messaging--search)
4. [Phase 3 — AI Layer](#4-phase-3--ai-layer)
5. [Phase 4 — Production Hardening](#5-phase-4--production-hardening)
6. [Tech Decisions](#6-tech-decisions)
7. [Free AI Model Setup Guide](#7-free-ai-model-setup-guide)
8. [Risk Register](#8-risk-register)

---

## 1. Project Overview

SmartHire AI is an end-to-end intelligent recruitment platform that automates the hiring lifecycle from job posting through offer letter. The system ingests candidate resumes, scores them against job descriptions using AI, moves candidates through configurable hiring pipelines, schedules interviews, and notifies stakeholders in real-time.

**Key goals:**
- Demonstrate senior-level, production-quality microservice patterns
- Zero licensing cost on the AI layer (free-tier models only)
- Horizontally scalable event-driven architecture
- Portfolio-worthy codebase showcasing Kafka, RabbitMQ, Elasticsearch, Qdrant, Spring AI, OAuth2

---

## 2. Phase 1 — Foundation

**Duration**: Weeks 1–4  
**Goal**: Establish a working, end-to-end skeleton for all 8 services with authentication, basic CRUD, and database migrations.

### 2.1 Goals
- [ ] All 8 Spring Boot services start successfully
- [ ] OAuth2 Authorization Server issues tokens; all services validate them
- [ ] Database migrations run on startup via Flyway for every service
- [ ] API Gateway routes authenticated requests to downstream services
- [ ] Docker Compose brings up all infrastructure in one command

### 2.2 Services to Build

#### AUTH SERVICE (port 8081)
- Spring Authorization Server 1.2.x
- Grant types: `authorization_code` (browser SPA), `client_credentials` (service-to-service)
- Registered clients: `smarthire-spa`, `smarthire-m2m`
- JWT access tokens with custom claims: `roles`, `tenant_id`, `user_id`
- PostgreSQL-backed: registered clients, authorizations, consent records stored via Spring-managed schema
- Redis token cache (avoid DB hit on every resource server validation)
- PKCE enforcement for SPA client
- Refresh token rotation

**Deliverables:**
- `POST /oauth2/token` — standard token endpoint
- `GET /oauth2/jwks` — public key endpoint for resource server validation
- `GET /userinfo` — OIDC userinfo endpoint
- `POST /auth/register` — custom user registration endpoint
- `POST /auth/login` — form login (delegated to auth server)
- Flyway migration `V1__init_auth_schema.sql`

#### API GATEWAY (port 8080)
- Spring Cloud Gateway (reactive, non-blocking)
- Routes: `/api/jobs/**` → job-service, `/api/candidates/**` → candidate-service, etc.
- Global filter: JWT validation (introspection via auth-service JWKS)
- Rate limiting filter: Redis-backed, per-user sliding window (100 req/min default)
- CORS global configuration
- Circuit breaker: Resilience4j per route
- Request/response logging filter (MDC with trace-id propagation)

**Deliverables:**
- `application.yml` with all 7 downstream routes
- `SecurityConfig.java` — JWT resource server config
- `RateLimitingFilter.java`
- `LoggingFilter.java`

#### JOB SERVICE (port 8082)
- Job posting CRUD with status lifecycle: `DRAFT → OPEN → PAUSED → CLOSED → ARCHIVED`
- Skill tagging (many-to-many: jobs ↔ skills)
- Department and location management
- Salary range, experience level, employment type
- Job approval workflow (recruiter creates → hr_manager approves → published)
- Publish event to Kafka: `job.events` topic on status change

**Flyway migrations:**
- `V1__init_job_schema.sql` — departments, locations, skills, jobs, job_skills tables
- `V2__job_approval_workflow.sql` — approval_requests table

**REST endpoints:**
- `POST /api/jobs` — create job posting
- `GET /api/jobs/{id}` — get job
- `PUT /api/jobs/{id}` — update job
- `DELETE /api/jobs/{id}` — soft delete
- `POST /api/jobs/{id}/publish` — submit for approval
- `POST /api/jobs/{id}/approve` — HR manager approves
- `GET /api/jobs` — paginated list with filters

#### CANDIDATE SERVICE (port 8083)
- Candidate profile management
- Resume upload (multipart → stored locally or S3-compatible)
- Resume parsing (text extraction via Apache PDFBox/Tika)
- Skills extraction (keyword matching, later replaced by AI in Phase 3)
- Application linking: candidate applies to a job posting

**Flyway migrations:**
- `V1__init_candidate_schema.sql` — candidates, resumes, candidate_skills, applications tables

**REST endpoints:**
- `POST /api/candidates` — create candidate profile
- `POST /api/candidates/{id}/resume` — upload resume
- `GET /api/candidates/{id}` — get candidate with parsed skills
- `POST /api/applications` — apply to a job

#### PIPELINE SERVICE (port 8084)
- Configurable hiring pipeline per job (stages: Screening, Phone Interview, Technical, HR, Offer, Hired, Rejected)
- Candidate progresses through stages: `PipelineEntry` records with timestamps
- Stage transition produces Kafka event
- Interview scheduling (time slot, interviewer assignment)
- Notes and feedback per stage

**Flyway migrations:**
- `V1__init_pipeline_schema.sql` — pipeline_templates, pipeline_stages, pipeline_entries, interviews, stage_feedback

**REST endpoints:**
- `POST /api/pipelines/templates` — create pipeline template for a job
- `POST /api/pipelines/entries` — enroll candidate in pipeline
- `PUT /api/pipelines/entries/{id}/advance` — move to next stage
- `POST /api/pipelines/interviews` — schedule interview

#### NOTIFICATION SERVICE (port 8087)
- Consumes Kafka `notification.events` topic
- Routes to RabbitMQ exchanges based on notification type
- Email via JavaMailSender (SMTP — Gmail / SendGrid free tier)
- SMS via Twilio (trial) or log-only stub
- Push via Firebase FCM (free)
- Thymeleaf HTML email templates
- Retry with exponential backoff for failed deliveries
- Delivery status tracking in DB

**Flyway migrations:**
- `V1__init_notification_schema.sql` — notification_log, delivery_attempts

### 2.3 Phase 1 Deliverables Checklist

```
✅ Parent pom.xml with all 8 modules
✅ Docker Compose (all infrastructure)
✅ auth-service: OAuth2 server, JWT, user registration
✅ api-gateway: routing, JWT validation, rate limiting
✅ job-service: CRUD, status lifecycle, Kafka publish
✅ candidate-service: profile, resume upload & parsing
✅ pipeline-service: stages, advancement, interview scheduling
✅ notification-service: Kafka consumer → RabbitMQ → email/SMS
✅ Flyway migrations for all 6 services with databases
✅ Postman collection for all endpoints
```

---

## 3. Phase 2 — Messaging & Search

**Duration**: Weeks 5–8  
**Goal**: Harden the event-driven backbone, implement full-text and semantic search, and ensure transactional consistency.

### 3.1 Goals
- [ ] Transactional Outbox Pattern implemented in job-service and candidate-service
- [ ] Kafka consumers idempotent (exactly-once semantics via Kafka transactions)
- [ ] Elasticsearch indexes populated via Kafka consumers in search-service
- [ ] Full-text job search working: keyword, location, skill filters
- [ ] Semantic (vector) search working via Qdrant

### 3.2 Services to Build/Enhance

#### SEARCH SERVICE (port 8085)
- Consumes `job.events` and `candidate.events` from Kafka
- Maintains Elasticsearch indexes:
  - `smarthire_jobs` index: job title, description, skills, location, salary, status
  - `smarthire_candidates` index: name, skills, experience, education
- Full-text search endpoints with faceting, highlighting, pagination
- Semantic search: generate embeddings via Sentence Transformers (free local model) or Gemini embeddings API, store in Qdrant
- Hybrid search: combine BM25 (ES) + cosine similarity (Qdrant) results

**REST endpoints:**
- `GET /api/search/jobs?q=&skills=&location=&page=` — full-text job search
- `GET /api/search/jobs/semantic?q=` — semantic job search
- `GET /api/search/candidates?skills=&experience=` — candidate search (internal)
- `POST /api/search/jobs/index/{id}` — manual re-index trigger
- `GET /api/search/jobs/suggest?q=` — autocomplete suggestions

#### Transactional Outbox in Job Service & Candidate Service
- `outbox_events` table per service
- Kafka producer writes to outbox in same DB transaction as business data
- `OutboxPoller` scheduled task reads unprocessed events, publishes to Kafka, marks as processed
- Prevents dual-write problem: either both DB record and Kafka event exist, or neither

#### Kafka Consumers — Idempotency
- Each consumer tracks `processed_events` table with event UUID
- Kafka `enable.idempotence=true` on producers
- Consumer group offsets committed after successful processing
- Dead Letter Topic (DLT) for events that fail after 3 retries

### 3.3 Phase 2 Deliverables Checklist

```
✅ Outbox pattern in job-service and candidate-service
✅ search-service: ES indexes populated from Kafka
✅ Full-text job search with filters and facets
✅ Qdrant collection created, embeddings stored
✅ Semantic hybrid search endpoint
✅ Dead Letter Topics and monitoring
✅ Kibana dashboard for job search analytics
```

---

## 4. Phase 3 — AI Layer

**Duration**: Weeks 9–12  
**Goal**: Add intelligent AI features using 100% free-tier models.

### 4.1 Goals
- [ ] AI Service operational with multi-provider support (Gemini / OpenRouter / Ollama)
- [ ] Resume parsing and skill extraction via LLM
- [ ] Candidate-to-job fit scoring (0–100 score)
- [ ] AI-generated interview questions per job/stage
- [ ] Embedding generation for semantic search
- [ ] Hallucination-resistant RAG pipeline for candidate Q&A

### 4.2 AI Service (port 8086)

#### Resume Analysis
- Extract: skills, experience years, education, previous companies, project highlights
- Structured JSON output via Spring AI `BeanOutputConverter`
- Prompt: few-shot examples to ensure consistent extraction

#### Candidate Scoring
- Compare extracted candidate skills/experience with job requirements
- Output: overall score (0–100), skill match %, experience match, red flags, strengths
- Chain of Thought prompting for explainability

#### Interview Question Generation
- Input: job description, stage (screening / technical / HR), candidate resume summary
- Output: 10 tailored questions with expected answer hints
- Stage-aware: different question styles per stage

#### RAG Pipeline (Candidate Q&A)
- HR can ask: "Which candidates have Python + AWS experience with 3+ years?"
- Flow: query → embed → Qdrant similarity search → retrieve top-k candidate chunks → LLM synthesis → answer
- Prevents hallucination: LLM only uses retrieved context

#### Embedding Generation
- Used by search-service for semantic indexing
- Provider: Gemini `text-embedding-004` (free tier, 1500 req/day)
- Fallback: Ollama `nomic-embed-text` (unlimited, local)

### 4.3 Phase 3 Deliverables Checklist

```
✅ ai-service: multi-provider AI client with fallback chain
✅ Resume parsing endpoint (structured JSON output)
✅ Candidate scoring with explanation
✅ Interview question generation
✅ RAG pipeline for HR query
✅ Embedding generation endpoint
✅ AI result stored in candidate-service DB
✅ AI score displayed in pipeline UI
```

---

## 5. Phase 4 — Production Hardening

**Duration**: Weeks 13–16  
**Goal**: Make the system production-ready: observability, Kubernetes, CI/CD, security audit.

### 5.1 Goals
- [ ] All services containerized with multi-stage Dockerfiles
- [ ] Kubernetes Helm charts for all services
- [ ] Prometheus + Grafana dashboards (JVM, Kafka lag, API latency)
- [ ] Distributed tracing with OpenTelemetry → Jaeger
- [ ] Security penetration testing checklist passed
- [ ] CI/CD pipeline (GitHub Actions)

### 5.2 Deliverables Checklist

```
✅ Multi-stage Dockerfile per service (JRE 17 slim base)
✅ Helm chart: smarthire-infra (PostgreSQL, Redis, Kafka, ES, Qdrant)
✅ Helm chart per microservice
✅ GitHub Actions: build → test → docker push → helm deploy
✅ Prometheus scrape configs for all services
✅ Grafana dashboards: API Gateway, Kafka Lag, DB connections
✅ OpenTelemetry agent attached to all JVMs
✅ Jaeger distributed trace visualization
✅ OWASP ZAP baseline scan passing
✅ Secrets management via Kubernetes Secrets / Vault
✅ Horizontal Pod Autoscaler for job-service and ai-service
✅ PodDisruptionBudget for all stateful sets
```

---

## 6. Tech Decisions

### 6.1 Why BOTH Kafka AND RabbitMQ?

| Concern | Kafka | RabbitMQ |
|---|---|---|
| **Model** | Distributed commit log (pull-based consumers) | Message broker (push-based consumers) |
| **Retention** | Long-term (days/weeks), replayable | Short-lived, deleted after ACK |
| **Use case here** | Domain events (job published, candidate applied, pipeline advanced) — high throughput, fan-out to multiple consumers | Task dispatch for notifications — guaranteed delivery, per-message TTL, dead-lettering |
| **Ordering** | Partition-level ordering by entity key | Queue-level FIFO |
| **Why not just Kafka for notifications?** | Kafka consumers are polling and stateless; Rabbit's per-queue consumer semantics + per-message ACK + priority queues suit notification retry/routing better | — |
| **Why not just RabbitMQ for events?** | Rabbit queues are destructive reads; replaying events (e.g., re-indexing ES after a bug) would require re-publishing. Kafka log retention makes replay trivial. | — |

**Rule of thumb applied:**
- **Kafka** = "what happened in the domain" (domain events, audit log, event sourcing)
- **RabbitMQ** = "do this task exactly once" (send email, send SMS, run a job)

### 6.2 Transactional Outbox Pattern

**Problem**: A service needs to both save to PostgreSQL and publish to Kafka atomically. If the service saves to DB then crashes before publishing, the event is lost. If it publishes then crashes before DB commit, the event exists without the data.

**Solution — Transactional Outbox:**
```
BEGIN TRANSACTION
  INSERT INTO jobs (...)         -- business data
  INSERT INTO outbox_events (...) -- event record in same DB
COMMIT

-- Separate background process (OutboxPoller):
SELECT * FROM outbox_events WHERE processed = false
FOR UPDATE SKIP LOCKED           -- prevents duplicate processing
  → Publish to Kafka
  → UPDATE outbox_events SET processed = true
```

**Benefits:**
- Exactly-once publishing guarantee
- No distributed transaction (2PC) needed
- Works with Flyway schema evolution

### 6.3 RAG vs. Fine-Tuning Decision

| Factor | RAG (chosen) | Fine-Tuning |
|---|---|---|
| **Data freshness** | Real-time — new candidates/jobs searchable immediately | Requires re-training per data update |
| **Cost** | Zero (free models + local Qdrant) | GPU compute for fine-tuning ($$$) |
| **Explainability** | Can cite retrieved chunks | Black-box |
| **Accuracy for structured data** | Very good with good retrieval | Excellent but overkill for HR data |
| **Implementation complexity** | Moderate (chunking, embedding, retrieval) | High (dataset prep, training loop, evaluation) |

**Decision: Use RAG.** The HR domain data (resumes, job descriptions) changes constantly; fine-tuning would require continuous retraining. RAG with Qdrant gives sub-second semantic retrieval and accurate, grounded answers.

### 6.4 Database Per Service

Each microservice owns its own PostgreSQL database (strict isolation):

| Service | Database |
|---|---|
| auth-service | `smarthire_auth` |
| job-service | `smarthire_job` |
| candidate-service | `smarthire_candidate` |
| pipeline-service | `smarthire_pipeline` |
| notification-service | `smarthire_notification` |
| search-service (metadata) | `smarthire_search_meta` |

No cross-service DB joins. Data composition at the API Gateway or via events only.

### 6.5 Why Spring AI?

- Abstracts multiple AI providers behind one interface: `ChatClient`, `EmbeddingClient`
- Provider swap: change `spring.ai.openai.api-key` to point at OpenRouter (Llama), or set Ollama base URL
- Built-in `BeanOutputConverter` for structured JSON extraction
- Native Spring Boot autoconfiguration
- Growing ecosystem with RAG, vector store, function calling support

---

## 7. Free AI Model Setup Guide

### 7.1 Google Gemini 1.5 Flash (Primary LLM)

**Free tier limits**: 15 RPM, 1 million TPM, 1500 req/day

**Setup:**
1. Go to https://aistudio.google.com
2. Click **Get API Key** → Create API Key in new project
3. Copy the key → add to `.env`:
   ```
   GEMINI_API_KEY=AIza...your_key_here
   ```
4. Spring AI configuration:
   ```yaml
   spring:
     ai:
       vertex:
         ai:
           gemini:
             api-key: ${GEMINI_API_KEY}
             chat:
               options:
                 model: gemini-1.5-flash
   ```

**Models available free:**
- `gemini-1.5-flash` — fast, good for structured extraction
- `gemini-1.5-flash-8b` — even faster, lighter
- `text-embedding-004` — 768-dim embeddings, free

### 7.2 Llama 3.1 via OpenRouter (Secondary LLM)

**Free tier**: Several models are free on OpenRouter (rate-limited)

**Setup:**
1. Go to https://openrouter.ai → Sign up
2. Create API key → `.env`:
   ```
   OPENROUTER_API_KEY=sk-or-...your_key
   ```
3. Spring AI configuration (OpenRouter is OpenAI-compatible):
   ```yaml
   spring:
     ai:
       openai:
         api-key: ${OPENROUTER_API_KEY}
         base-url: https://openrouter.ai/api
         chat:
           options:
             model: meta-llama/llama-3.1-8b-instruct:free
   ```

**Free models on OpenRouter (as of 2025):**
- `meta-llama/llama-3.1-8b-instruct:free`
- `google/gemma-2-9b-it:free`
- `mistralai/mistral-7b-instruct:free`
- `nousresearch/hermes-3-llama-3.1-405b:free` (rate-limited)

### 7.3 Ollama (Local Fallback — Zero Cost, No Rate Limits)

**Setup:**
```bash
# Install Ollama
curl -fsSL https://ollama.com/install.sh | sh

# Pull models
ollama pull llama3.1          # 4.7 GB — general purpose
ollama pull nomic-embed-text  # 274 MB — embeddings
ollama pull mistral           # 4.1 GB — alternative

# Start Ollama server (runs on port 11434 by default)
ollama serve
```

**Spring AI configuration:**
```yaml
spring:
  ai:
    ollama:
      base-url: http://localhost:11434
      chat:
        options:
          model: llama3.1
      embedding:
        options:
          model: nomic-embed-text
```

### 7.4 AI Provider Fallback Chain (ai-service)

```java
@Component
public class AiFallbackChain {

    // Priority: Gemini Flash → OpenRouter Llama → Ollama Local
    private final List<ChatClient> providers;

    public String complete(String prompt) {
        for (ChatClient client : providers) {
            try {
                return client.prompt(prompt).call().content();
            } catch (Exception e) {
                log.warn("AI provider {} failed: {}", client.getClass().getSimpleName(), e.getMessage());
            }
        }
        throw new AiServiceUnavailableException("All AI providers exhausted");
    }
}
```

### 7.5 Embedding Model Selection

| Model | Provider | Dimensions | Cost | Quality |
|---|---|---|---|---|
| `text-embedding-004` | Google (free) | 768 | Free (1500/day) | Excellent |
| `nomic-embed-text` | Ollama (local) | 768 | Free (unlimited) | Good |
| `all-MiniLM-L6-v2` | HuggingFace (local) | 384 | Free (unlimited) | Moderate |

**Strategy**: Use Gemini embeddings during working hours; switch to Ollama `nomic-embed-text` when daily quota is exhausted or during batch operations.

---

## 8. Risk Register

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| Gemini free tier rate limit hit | High | Medium | Fallback to OpenRouter → Ollama |
| Kafka consumer lag during load test | Medium | High | Increase partition count, tune `max.poll.records` |
| Elasticsearch memory (requires 2GB heap) | Medium | High | Limit heap in docker-compose `-Xms512m -Xmx1g` for local dev |
| PostgreSQL connection pool exhaustion | Low | High | PgBouncer in Phase 4; tune HikariCP max-pool-size |
| Resume PDF parsing failures | Medium | Medium | Fallback to raw text extraction; flag for manual review |
| AI hallucination in scoring | Medium | High | RAG grounding; always show source chunks to HR reviewer |
