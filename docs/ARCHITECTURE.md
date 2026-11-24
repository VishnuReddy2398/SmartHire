# SmartHire AI — Architecture Reference

> **Version**: 1.0  
> **Last Updated**: 2026-11-24

---

## Table of Contents

1. [Service Catalog](#1-service-catalog)
2. [Kafka Event Catalog](#2-kafka-event-catalog)
3. [RabbitMQ Topology](#3-rabbitmq-topology)
4. [Database Schema Overview](#4-database-schema-overview)
5. [Security Model](#5-security-model)
6. [Data Flow Diagrams](#6-data-flow-diagrams)

---

## 1. Service Catalog

### 1.1 Auth Service (port 8081)

**Responsibilities:**
- Acts as an **OAuth2 Authorization Server** using Spring Authorization Server 1.2.x
- Issues JWT access tokens and opaque refresh tokens
- Manages user accounts, roles, and tenants (multi-tenant aware)
- Provides OIDC discovery endpoint for automatic configuration by resource servers
- Stores registered OAuth2 clients, authorizations, and consent records in PostgreSQL

**APIs:**
| Endpoint | Method | Description |
|---|---|---|
| `/oauth2/token` | POST | Standard OAuth2 token endpoint |
| `/oauth2/authorize` | GET | Authorization endpoint (PKCE) |
| `/oauth2/jwks` | GET | JWKS public key endpoint |
| `/oauth2/introspect` | POST | Token introspection |
| `/oauth2/revoke` | POST | Token revocation |
| `/.well-known/openid-configuration` | GET | OIDC discovery |
| `/userinfo` | GET | OIDC user info |
| `/auth/register` | POST | Custom user registration |

**Technology stack:**
- Spring Authorization Server 1.2.x
- Spring Security 6.x
- Spring Data JPA + PostgreSQL (`smarthire_auth`)
- Spring Data Redis (token cache, session)

**Key design decisions:**
- PKCE (`S256`) enforced for SPA client
- Refresh token rotation on every use
- Custom JWT claims enricher: adds `roles`, `tenant_id`, `user_id`, `email`
- Redis caches JWKS public keys to avoid DB round-trips on every resource server validation

---

### 1.2 API Gateway (port 8080)

**Responsibilities:**
- Single entry point for all client traffic
- Routes requests to downstream microservices
- Validates JWTs (resource server mode — verifies signature against JWKS, checks expiry)
- Applies per-user rate limiting (Redis-backed sliding window)
- Propagates `X-User-Id`, `X-Tenant-Id`, `X-Roles` headers to downstream services
- Circuit breaker per route (Resilience4j)
- Global request/response logging with MDC trace-id

**Routes:**
| Path Prefix | Downstream Service | Strip Prefix |
|---|---|---|
| `/api/auth/**` | auth-service:8081 | No |
| `/api/jobs/**` | job-service:8082 | No |
| `/api/candidates/**` | candidate-service:8083 | No |
| `/api/pipelines/**` | pipeline-service:8084 | No |
| `/api/search/**` | search-service:8085 | No |
| `/api/ai/**` | ai-service:8086 | No |
| `/api/notifications/**` | notification-service:8087 | No |

**Technology stack:**
- Spring Cloud Gateway (reactive / WebFlux)
- Spring Security 6.x (Resource Server JWT)
- Spring Data Redis (rate limiting)
- Resilience4j (circuit breaker, retry)

---

### 1.3 Job Service (port 8082)

**Responsibilities:**
- Full lifecycle management of job postings
- Status machine: `DRAFT → PENDING_APPROVAL → OPEN → PAUSED → CLOSED → ARCHIVED`
- Skill taxonomy management (global skills catalog)
- Department and location management
- Job approval workflow (recruiter creates → HR manager approves)
- Publishes domain events to Kafka via Transactional Outbox
- Triggers search indexing via Kafka events (search-service listens)

**Owned database:** `smarthire_job`

**Core tables:**
- `jobs` — job postings
- `departments` — organizational departments
- `locations` — office/remote locations
- `skills` — global skill catalog
- `job_skills` — many-to-many job ↔ skills
- `approval_requests` — approval workflow tracking
- `outbox_events` — transactional outbox for Kafka

**Technology stack:**
- Spring Boot 3.2.x
- Spring Data JPA + PostgreSQL
- Spring Kafka (producer)
- Flyway (migrations)

---

### 1.4 Candidate Service (port 8083)

**Responsibilities:**
- Candidate profile management (personal info, contact, LinkedIn)
- Resume upload and storage (multipart, stored to filesystem or S3)
- Resume text extraction (Apache PDFBox for PDF, Apache Tika for DOC/DOCX)
- Initial skill extraction (keyword matching against global skills catalog)
- Job application management (candidate ↔ job many-to-many)
- Stores AI analysis results (scores, extracted skills) from ai-service
- Publishes `candidate.events` to Kafka

**Owned database:** `smarthire_candidate`

**Core tables:**
- `candidates` — candidate profiles
- `resumes` — resume file metadata (path, type, upload time)
- `candidate_skills` — extracted skills per candidate
- `applications` — job applications (candidate ↔ job)
- `ai_analysis_results` — AI score, extracted data, timestamps
- `outbox_events` — transactional outbox

**Technology stack:**
- Spring Boot 3.2.x
- Spring Data JPA + PostgreSQL
- Spring Kafka (producer)
- Apache PDFBox 3.x + Apache Tika 2.x (resume parsing)
- Spring Content (file storage abstraction)

---

### 1.5 Pipeline Service (port 8084)

**Responsibilities:**
- Configurable hiring pipeline templates per job
- Default stages: `SCREENING → PHONE_INTERVIEW → TECHNICAL → HR_INTERVIEW → OFFER → HIRED / REJECTED`
- Stage advancement with mandatory feedback recording
- Interview scheduling (time slot, meeting link, interviewer assignment)
- Publish `pipeline.events` to Kafka on stage transitions
- Notify notification-service of interview schedules

**Owned database:** `smarthire_pipeline`

**Core tables:**
- `pipeline_templates` — template definitions per job
- `pipeline_stages` — ordered stages in a template
- `pipeline_entries` — candidate's current position in a pipeline
- `stage_transitions` — history of all stage changes
- `interviews` — scheduled interview records
- `stage_feedback` — interviewer notes and ratings per stage

**Technology stack:**
- Spring Boot 3.2.x
- Spring Data JPA + PostgreSQL
- Spring Kafka (producer)
- Flyway

---

### 1.6 Search Service (port 8085)

**Responsibilities:**
- Consumes `job.events` and `candidate.events` from Kafka
- Maintains Elasticsearch indexes (`smarthire_jobs`, `smarthire_candidates`)
- Provides full-text search with filters, facets, highlighting, pagination
- Generates and stores vector embeddings in Qdrant for semantic search
- Implements hybrid search: BM25 (Elasticsearch) + cosine similarity (Qdrant) result fusion
- Autocomplete suggestions via ES edge n-gram analyzer

**Owned database:** `smarthire_search_meta` (indexing state, failed event tracking)

**Elasticsearch indexes:**
- `smarthire_jobs` — job_id, title, description, skills, location, salary_min, salary_max, status, created_at
- `smarthire_candidates` — candidate_id, name, skills, experience_years, education, summary

**Qdrant collections:**
- `job_embeddings` — 768-dim vectors, payload: job_id, title
- `candidate_embeddings` — 768-dim vectors, payload: candidate_id, name

**Technology stack:**
- Spring Boot 3.2.x
- Spring Data Elasticsearch 5.2.x
- Spring Kafka (consumer)
- Qdrant Java client
- Spring AI (embedding generation)

---

### 1.7 AI Service (port 8086)

**Responsibilities:**
- Multi-provider AI client with fallback chain: Gemini Flash → OpenRouter Llama → Ollama
- **Resume Analysis**: structured extraction of skills, experience, education
- **Candidate Scoring**: 0–100 fit score with explanation per job
- **Interview Question Generation**: tailored questions per stage
- **RAG Q&A**: HR natural language queries about candidate pool
- **Embedding Generation**: used by search-service
- Publishes `ai.analysis.results` to Kafka for downstream consumers
- Stores analysis results via event (candidate-service persists them)

**Technology stack:**
- Spring Boot 3.2.x
- Spring AI 1.0.0-M6 (ChatClient, EmbeddingClient, BeanOutputConverter)
- Google Gemini API (spring-ai-vertex-ai-gemini)
- OpenAI-compatible client → OpenRouter (Llama 3.1)
- Ollama (local fallback)
- Spring Kafka (producer + consumer)

---

### 1.8 Notification Service (port 8087)

**Responsibilities:**
- Consumes `notification.events` Kafka topic
- Routes notification tasks to RabbitMQ exchanges based on channel type (EMAIL, SMS, PUSH)
- RabbitMQ consumers process each channel independently with retry logic
- **Email**: Spring JavaMailSender + Thymeleaf HTML templates (Gmail SMTP free)
- **SMS**: Twilio REST API (trial — 15 USD credit) or log-only stub
- **Push**: Firebase Cloud Messaging (FCM — free)
- Tracks delivery status and retry attempts in DB
- Exponential backoff on delivery failure (1s, 5s, 30s, 5min)

**Owned database:** `smarthire_notification`

**Core tables:**
- `notification_log` — every notification request
- `delivery_attempts` — per-attempt status and error

**Technology stack:**
- Spring Boot 3.2.x
- Spring Kafka (consumer)
- Spring AMQP + RabbitMQ
- Spring Mail (JavaMailSender)
- Thymeleaf (email templates)
- Flyway

---

## 2. Kafka Event Catalog

### 2.1 Kafka Configuration

| Setting | Value |
|---|---|
| Brokers | `localhost:9092` (dev) |
| Replication factor | 1 (dev), 3 (prod) |
| Default partitions | 3 (dev), 12 (prod) |
| Producer acks | `all` |
| Producer `enable.idempotence` | `true` |
| Consumer isolation level | `read_committed` |
| Auto-create topics | Disabled (topics pre-created) |

### 2.2 Topic Catalog

#### Topic: `job.events`
| Field | Value |
|---|---|
| **Partitions** | 6 |
| **Retention** | 7 days |
| **Key** | `jobId` (string) — ensures ordering per job |
| **Producer** | job-service |
| **Consumers** | search-service, pipeline-service, notification-service |

**Event types on this topic:**

| Event Type | Trigger | Payload Fields |
|---|---|---|
| `JOB_CREATED` | New job draft created | jobId, title, departmentId, recruiterId, createdAt |
| `JOB_SUBMITTED_FOR_APPROVAL` | Recruiter submits for approval | jobId, title, approverId, submittedAt |
| `JOB_APPROVED` | HR manager approves | jobId, title, approvedBy, approvedAt, openPositions |
| `JOB_REJECTED` | HR manager rejects | jobId, rejectionReason, rejectedBy |
| `JOB_PUBLISHED` | Job goes live | jobId, title, description, skills, location, salary, employmentType |
| `JOB_PAUSED` | Job temporarily paused | jobId, pausedBy, reason |
| `JOB_CLOSED` | Job closed (filled / cancelled) | jobId, closedBy, closedAt, reason |
| `JOB_ARCHIVED` | Job archived | jobId, archivedAt |
| `JOB_UPDATED` | Job details updated while open | jobId, updatedFields, updatedAt |

---

#### Topic: `candidate.events`
| Field | Value |
|---|---|
| **Partitions** | 6 |
| **Retention** | 14 days |
| **Key** | `candidateId` |
| **Producer** | candidate-service |
| **Consumers** | search-service, ai-service, notification-service |

| Event Type | Trigger | Payload Fields |
|---|---|---|
| `CANDIDATE_REGISTERED` | New candidate profile created | candidateId, name, email, createdAt |
| `RESUME_UPLOADED` | Resume file uploaded | candidateId, resumeId, fileType, uploadedAt |
| `RESUME_PARSED` | Text extracted from resume | candidateId, resumeId, extractedText, parsedSkills |
| `CANDIDATE_APPLIED` | Candidate applies to a job | candidateId, jobId, applicationId, appliedAt |
| `CANDIDATE_PROFILE_UPDATED` | Profile data changed | candidateId, updatedFields |

---

#### Topic: `pipeline.events`
| Field | Value |
|---|---|
| **Partitions** | 6 |
| **Retention** | 30 days |
| **Key** | `pipelineEntryId` |
| **Producer** | pipeline-service |
| **Consumers** | notification-service, ai-service |

| Event Type | Trigger | Payload Fields |
|---|---|---|
| `CANDIDATE_ENROLLED_IN_PIPELINE` | Candidate enters hiring pipeline | pipelineEntryId, candidateId, jobId, initialStage, enrolledAt |
| `STAGE_ADVANCED` | Candidate moves to next stage | pipelineEntryId, candidateId, jobId, fromStage, toStage, advancedBy, advancedAt |
| `STAGE_REJECTED` | Candidate rejected at a stage | pipelineEntryId, candidateId, jobId, stage, rejectionReason, rejectedAt |
| `INTERVIEW_SCHEDULED` | Interview created | interviewId, pipelineEntryId, candidateId, interviewerId, scheduledAt, meetingLink |
| `INTERVIEW_COMPLETED` | Interviewer marks complete | interviewId, candidateId, interviewerId, completedAt |
| `OFFER_EXTENDED` | Offer letter sent | pipelineEntryId, candidateId, offeredSalary, offerExpiresAt |
| `OFFER_ACCEPTED` | Candidate accepts offer | pipelineEntryId, candidateId, acceptedAt |
| `OFFER_DECLINED` | Candidate declines offer | pipelineEntryId, candidateId, declineReason |
| `CANDIDATE_HIRED` | Candidate officially hired | pipelineEntryId, candidateId, jobId, startDate |

---

#### Topic: `ai.analysis.requests`
| Field | Value |
|---|---|
| **Partitions** | 3 |
| **Retention** | 3 days |
| **Key** | `requestId` |
| **Producer** | candidate-service |
| **Consumers** | ai-service |

| Event Type | Trigger | Payload Fields |
|---|---|---|
| `RESUME_ANALYSIS_REQUESTED` | Resume parsed, needs AI analysis | requestId, candidateId, resumeId, resumeText, requestedAt |
| `CANDIDATE_SCORING_REQUESTED` | Candidate applied to job | requestId, candidateId, jobId, resumeText, jobDescription |
| `INTERVIEW_QUESTIONS_REQUESTED` | Pipeline stage requires questions | requestId, jobId, candidateId, stage, jobDescription, resumeSummary |

---

#### Topic: `ai.analysis.results`
| Field | Value |
|---|---|
| **Partitions** | 3 |
| **Retention** | 7 days |
| **Key** | `requestId` |
| **Producer** | ai-service |
| **Consumers** | candidate-service |

| Event Type | Trigger | Payload Fields |
|---|---|---|
| `RESUME_ANALYSIS_COMPLETED` | AI finished parsing resume | requestId, candidateId, extractedSkills, yearsExperience, education, summary, modelUsed |
| `CANDIDATE_SCORED` | AI scored candidate vs job | requestId, candidateId, jobId, overallScore, skillMatchPct, experienceMatchPct, strengths, redFlags, explanation |
| `INTERVIEW_QUESTIONS_GENERATED` | AI generated interview questions | requestId, jobId, stage, questions (array of {question, hint}) |

---

#### Topic: `notification.events`
| Field | Value |
|---|---|
| **Partitions** | 6 |
| **Retention** | 2 days |
| **Key** | `recipientId` |
| **Producer** | pipeline-service, job-service, candidate-service, ai-service |
| **Consumers** | notification-service |

| Event Type | Channel | Trigger | Payload Fields |
|---|---|---|---|
| `INTERVIEW_SCHEDULED_NOTIFICATION` | EMAIL + PUSH | Interview scheduled | recipientEmail, candidateName, jobTitle, interviewDateTime, meetingLink |
| `APPLICATION_RECEIVED_NOTIFICATION` | EMAIL | Candidate applied | recipientEmail, candidateName, jobTitle, applicationId |
| `STAGE_ADVANCED_NOTIFICATION` | EMAIL + PUSH | Candidate advanced | recipientEmail, candidateName, jobTitle, newStage |
| `REJECTION_NOTIFICATION` | EMAIL | Candidate rejected | recipientEmail, candidateName, jobTitle, politeRejectionMessage |
| `OFFER_LETTER_NOTIFICATION` | EMAIL | Offer extended | recipientEmail, candidateName, jobTitle, offeredSalary, offerExpiresAt, offerLetterUrl |
| `JOB_APPROVED_NOTIFICATION` | PUSH | Job approved | recipientId (recruiter), jobTitle, approvedBy |
| `AI_SCORE_READY_NOTIFICATION` | PUSH | AI score computed | recipientId (recruiter), candidateName, jobTitle, overallScore |

---

#### Topic: `job.events.DLT` / `candidate.events.DLT` / `pipeline.events.DLT`
- Dead Letter Topics: events that failed processing after 3 retries
- Consumed by an alerting/monitoring service (Phase 4)
- Retention: 7 days

---

### 2.3 Kafka Consumer Groups

| Consumer Group ID | Topic(s) Consumed | Service |
|---|---|---|
| `search-service-job-consumer` | `job.events` | search-service |
| `search-service-candidate-consumer` | `candidate.events` | search-service |
| `notification-service-consumer` | `notification.events` | notification-service |
| `ai-service-request-consumer` | `ai.analysis.requests` | ai-service |
| `candidate-service-ai-result-consumer` | `ai.analysis.results` | candidate-service |
| `pipeline-service-job-consumer` | `job.events` | pipeline-service |

---

## 3. RabbitMQ Topology

### 3.1 Virtual Host

| Setting | Value |
|---|---|
| Virtual Host | `/smarthire` |
| Admin User | `smarthire` |
| Admin Password | (from `.env`) |

### 3.2 Exchanges

| Exchange Name | Type | Durable | Purpose |
|---|---|---|---|
| `notification.direct` | direct | true | Routes to specific channel queues |
| `notification.fanout` | fanout | true | Broadcast to all notification channels |
| `notification.topic` | topic | true | Pattern-based routing (future use) |
| `notification.dead-letter` | direct | true | Dead letter exchange for failed messages |

### 3.3 Queues

| Queue Name | Exchange | Routing Key | TTL | Dead Letter Exchange | Purpose |
|---|---|---|---|---|---|
| `email.queue` | `notification.direct` | `notification.email` | 300000 ms | `notification.dead-letter` | Email delivery tasks |
| `sms.queue` | `notification.direct` | `notification.sms` | 180000 ms | `notification.dead-letter` | SMS delivery tasks |
| `push.queue` | `notification.direct` | `notification.push` | 60000 ms | `notification.dead-letter` | Push notification tasks |
| `email.priority.queue` | `notification.direct` | `notification.email.priority` | 60000 ms | `notification.dead-letter` | High-priority emails (offer letters) |
| `notification.dead.queue` | `notification.dead-letter` | `#` | — | — | Failed message accumulation |

### 3.4 Bindings

| Exchange | Queue | Routing Key |
|---|---|---|
| `notification.direct` | `email.queue` | `notification.email` |
| `notification.direct` | `sms.queue` | `notification.sms` |
| `notification.direct` | `push.queue` | `notification.push` |
| `notification.direct` | `email.priority.queue` | `notification.email.priority` |
| `notification.fanout` | `email.queue` | — (fanout, no key) |
| `notification.fanout` | `sms.queue` | — |
| `notification.fanout` | `push.queue` | — |
| `notification.dead-letter` | `notification.dead.queue` | `#` |

### 3.5 Message Flow (Notification Service)

```
Kafka Consumer (notification.events)
        │
        ▼
  NotificationRouter
        │
  ┌─────┴──────┐──────────────┐
  ▼            ▼              ▼
email.queue  sms.queue    push.queue
  │            │              │
  ▼            ▼              ▼
EmailConsumer SmsConsumer PushConsumer
  │            │              │
  ▼            ▼              ▼
JavaMailSender Twilio API  FCM API
```

### 3.6 Retry Strategy (RabbitMQ)

- Attempt 1: immediate
- Attempt 2: 1 second delay (via per-queue TTL + dead-letter loopback)
- Attempt 3: 5 seconds
- Attempt 4: 30 seconds
- After 4 failures: route to `notification.dead.queue` → alert ops team

---

## 4. Database Schema Overview

### 4.1 `smarthire_auth` (Auth Service)

```sql
-- Spring Authorization Server managed tables
oauth2_registered_client       -- OAuth2 clients (spa, m2m)
oauth2_authorization           -- active authorizations
oauth2_authorization_consent   -- user consent records

-- Custom tables
users (
    id UUID PRIMARY KEY,
    email VARCHAR(255) UNIQUE NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(255),
    tenant_id UUID,
    enabled BOOLEAN DEFAULT true,
    email_verified BOOLEAN DEFAULT false,
    created_at TIMESTAMP,
    updated_at TIMESTAMP
)

user_roles (
    user_id UUID REFERENCES users(id),
    role VARCHAR(50),    -- ROLE_ADMIN, ROLE_HR_MANAGER, ROLE_RECRUITER, ROLE_INTERVIEWER
    PRIMARY KEY (user_id, role)
)

tenants (
    id UUID PRIMARY KEY,
    name VARCHAR(255),
    plan VARCHAR(50),
    created_at TIMESTAMP
)
```

### 4.2 `smarthire_job` (Job Service)

```sql
departments (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    tenant_id UUID NOT NULL,
    created_at TIMESTAMP
)

locations (
    id UUID PRIMARY KEY,
    city VARCHAR(100),
    country VARCHAR(100),
    remote_type VARCHAR(20),  -- ONSITE, REMOTE, HYBRID
    timezone VARCHAR(50)
)

skills (
    id UUID PRIMARY KEY,
    name VARCHAR(100) UNIQUE NOT NULL,
    category VARCHAR(100),    -- PROGRAMMING, FRAMEWORK, DATABASE, CLOUD, SOFT_SKILL
    created_at TIMESTAMP
)

jobs (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    title VARCHAR(255) NOT NULL,
    description TEXT NOT NULL,
    department_id UUID REFERENCES departments(id),
    location_id UUID REFERENCES locations(id),
    recruiter_id UUID NOT NULL,         -- user_id from auth-service
    hr_manager_id UUID,                 -- approver user_id
    employment_type VARCHAR(30),        -- FULL_TIME, PART_TIME, CONTRACT, INTERNSHIP
    experience_level VARCHAR(20),       -- JUNIOR, MID, SENIOR, LEAD, PRINCIPAL
    salary_min NUMERIC(12,2),
    salary_max NUMERIC(12,2),
    currency VARCHAR(3) DEFAULT 'USD',
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    open_positions INT DEFAULT 1,
    application_deadline DATE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP,
    published_at TIMESTAMP,
    closed_at TIMESTAMP
)

job_skills (
    job_id UUID REFERENCES jobs(id),
    skill_id UUID REFERENCES skills(id),
    is_required BOOLEAN DEFAULT true,
    PRIMARY KEY (job_id, skill_id)
)

approval_requests (
    id UUID PRIMARY KEY,
    job_id UUID REFERENCES jobs(id) UNIQUE,
    requested_by UUID NOT NULL,
    requested_at TIMESTAMP NOT NULL,
    reviewed_by UUID,
    reviewed_at TIMESTAMP,
    status VARCHAR(20),               -- PENDING, APPROVED, REJECTED
    reviewer_notes TEXT
)

outbox_events (
    id UUID PRIMARY KEY,
    aggregate_type VARCHAR(100) NOT NULL,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMP NOT NULL,
    processed BOOLEAN DEFAULT false,
    processed_at TIMESTAMP
)
```

### 4.3 `smarthire_candidate` (Candidate Service)

```sql
candidates (
    id UUID PRIMARY KEY,
    user_id UUID,                    -- optional: linked auth user
    tenant_id UUID,
    full_name VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL,
    phone VARCHAR(30),
    linkedin_url VARCHAR(500),
    github_url VARCHAR(500),
    portfolio_url VARCHAR(500),
    location_city VARCHAR(100),
    location_country VARCHAR(100),
    years_experience NUMERIC(4,1),
    current_title VARCHAR(255),
    current_company VARCHAR(255),
    education_level VARCHAR(50),
    source VARCHAR(50),              -- DIRECT, LINKEDIN, REFERRAL, AGENCY
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
)

resumes (
    id UUID PRIMARY KEY,
    candidate_id UUID REFERENCES candidates(id),
    file_name VARCHAR(500) NOT NULL,
    file_type VARCHAR(20) NOT NULL,  -- PDF, DOCX, DOC
    file_path VARCHAR(1000),
    file_size_bytes BIGINT,
    raw_text TEXT,                   -- extracted text
    is_primary BOOLEAN DEFAULT false,
    uploaded_at TIMESTAMP NOT NULL,
    parsed_at TIMESTAMP
)

candidate_skills (
    id UUID PRIMARY KEY,
    candidate_id UUID REFERENCES candidates(id),
    skill_name VARCHAR(100) NOT NULL,
    proficiency VARCHAR(20),         -- BEGINNER, INTERMEDIATE, ADVANCED, EXPERT
    years_used NUMERIC(3,1),
    source VARCHAR(20),              -- RESUME_PARSED, AI_EXTRACTED, MANUALLY_ENTERED
    created_at TIMESTAMP
)

applications (
    id UUID PRIMARY KEY,
    candidate_id UUID REFERENCES candidates(id),
    job_id UUID NOT NULL,            -- references job-service (by ID, no FK)
    status VARCHAR(30) DEFAULT 'APPLIED',
    applied_at TIMESTAMP NOT NULL,
    cover_letter TEXT,
    source VARCHAR(50)
)

ai_analysis_results (
    id UUID PRIMARY KEY,
    candidate_id UUID REFERENCES candidates(id),
    job_id UUID,
    analysis_type VARCHAR(50),       -- RESUME_PARSE, CANDIDATE_SCORE, QUESTIONS
    model_used VARCHAR(100),
    input_tokens INT,
    output_tokens INT,
    result_payload JSONB NOT NULL,
    overall_score NUMERIC(5,2),
    created_at TIMESTAMP NOT NULL
)

outbox_events (
    id UUID PRIMARY KEY,
    aggregate_type VARCHAR(100) NOT NULL,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMP NOT NULL,
    processed BOOLEAN DEFAULT false,
    processed_at TIMESTAMP
)
```

### 4.4 `smarthire_pipeline` (Pipeline Service)

```sql
pipeline_templates (
    id UUID PRIMARY KEY,
    job_id UUID NOT NULL UNIQUE,     -- one pipeline template per job
    name VARCHAR(255) NOT NULL,
    created_by UUID NOT NULL,
    created_at TIMESTAMP NOT NULL
)

pipeline_stages (
    id UUID PRIMARY KEY,
    template_id UUID REFERENCES pipeline_templates(id),
    stage_name VARCHAR(50) NOT NULL, -- SCREENING, PHONE_INTERVIEW, TECHNICAL, HR, OFFER, HIRED, REJECTED
    stage_order INT NOT NULL,
    description TEXT,
    is_terminal BOOLEAN DEFAULT false
)

pipeline_entries (
    id UUID PRIMARY KEY,
    template_id UUID REFERENCES pipeline_templates(id),
    candidate_id UUID NOT NULL,
    job_id UUID NOT NULL,
    current_stage_id UUID REFERENCES pipeline_stages(id),
    status VARCHAR(30) DEFAULT 'ACTIVE',  -- ACTIVE, HIRED, REJECTED, WITHDRAWN
    enrolled_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
)

stage_transitions (
    id UUID PRIMARY KEY,
    entry_id UUID REFERENCES pipeline_entries(id),
    from_stage_id UUID REFERENCES pipeline_stages(id),
    to_stage_id UUID REFERENCES pipeline_stages(id),
    transitioned_by UUID NOT NULL,
    transitioned_at TIMESTAMP NOT NULL,
    notes TEXT
)

interviews (
    id UUID PRIMARY KEY,
    entry_id UUID REFERENCES pipeline_entries(id),
    stage_id UUID REFERENCES pipeline_stages(id),
    candidate_id UUID NOT NULL,
    interviewer_id UUID NOT NULL,
    scheduled_at TIMESTAMP NOT NULL,
    duration_minutes INT DEFAULT 60,
    meeting_link VARCHAR(500),
    meeting_platform VARCHAR(30),    -- GOOGLE_MEET, ZOOM, TEAMS
    status VARCHAR(20) DEFAULT 'SCHEDULED',  -- SCHEDULED, COMPLETED, CANCELLED, NO_SHOW
    completed_at TIMESTAMP
)

stage_feedback (
    id UUID PRIMARY KEY,
    interview_id UUID REFERENCES interviews(id),
    entry_id UUID REFERENCES pipeline_entries(id),
    stage_id UUID REFERENCES pipeline_stages(id),
    reviewer_id UUID NOT NULL,
    rating INT CHECK (rating BETWEEN 1 AND 5),
    recommendation VARCHAR(20),      -- ADVANCE, REJECT, HOLD
    notes TEXT,
    created_at TIMESTAMP NOT NULL
)
```

### 4.5 `smarthire_notification` (Notification Service)

```sql
notification_log (
    id UUID PRIMARY KEY,
    event_id VARCHAR(255) NOT NULL,  -- Kafka message key / UUID
    recipient_id UUID,
    recipient_email VARCHAR(255),
    recipient_phone VARCHAR(30),
    recipient_device_token VARCHAR(500),
    notification_type VARCHAR(50),   -- EMAIL, SMS, PUSH
    subject VARCHAR(500),
    template_name VARCHAR(100),
    template_data JSONB,
    status VARCHAR(30) DEFAULT 'PENDING',  -- PENDING, SENT, FAILED, DEAD_LETTERED
    created_at TIMESTAMP NOT NULL,
    last_attempt_at TIMESTAMP,
    sent_at TIMESTAMP
)

delivery_attempts (
    id UUID PRIMARY KEY,
    notification_id UUID REFERENCES notification_log(id),
    attempt_number INT NOT NULL,
    attempted_at TIMESTAMP NOT NULL,
    status VARCHAR(20),              -- SUCCESS, FAILURE
    error_message TEXT,
    provider_response VARCHAR(500)
)
```

### 4.6 `smarthire_search_meta` (Search Service)

```sql
index_tracking (
    id UUID PRIMARY KEY,
    entity_type VARCHAR(50) NOT NULL,  -- JOB, CANDIDATE
    entity_id UUID NOT NULL,
    es_index VARCHAR(100) NOT NULL,
    es_document_id VARCHAR(255),
    qdrant_collection VARCHAR(100),
    qdrant_point_id VARCHAR(255),
    last_indexed_at TIMESTAMP,
    index_status VARCHAR(20),          -- INDEXED, FAILED, PENDING
    failure_reason TEXT,
    UNIQUE (entity_type, entity_id)
)

failed_events (
    id UUID PRIMARY KEY,
    topic VARCHAR(255) NOT NULL,
    partition_num INT,
    offset_num BIGINT,
    event_type VARCHAR(100),
    payload JSONB,
    error_message TEXT,
    received_at TIMESTAMP NOT NULL,
    resolved BOOLEAN DEFAULT false
)
```

---

## 5. Security Model

### 5.1 OAuth2 Flows

#### Flow 1: Browser SPA (Authorization Code + PKCE)
```
1. User clicks "Login" in Angular app
2. Angular generates code_verifier, hashes to code_challenge (S256)
3. Redirect to Auth Server: /oauth2/authorize?
      response_type=code
      &client_id=smarthire-spa
      &redirect_uri=http://localhost:4200/callback
      &scope=openid profile email
      &code_challenge=<hash>
      &code_challenge_method=S256
4. User logs in (username/password form on Auth Server)
5. Auth Server redirects back with authorization code
6. Angular exchanges code for tokens: POST /oauth2/token
      grant_type=authorization_code
      &code=<code>
      &code_verifier=<original verifier>
7. Auth Server returns: access_token (JWT, 15min), refresh_token (opaque, 7 days), id_token
8. Angular stores tokens in memory (not localStorage — XSS protection)
9. Angular sends access_token as: Authorization: Bearer <jwt>
10. API Gateway validates JWT signature via JWKS endpoint
```

#### Flow 2: Service-to-Service (Client Credentials)
```
1. Microservice A needs to call Microservice B directly (rare — most comms via Kafka)
2. Service A calls: POST /oauth2/token
      grant_type=client_credentials
      &client_id=smarthire-m2m
      &client_secret=<secret>
      &scope=internal.read internal.write
3. Auth Server returns: access_token (JWT, 1 hour)
4. Service A calls Service B with Bearer token
5. Service B validates via JWT (no introspection — stateless validation)
```

### 5.2 JWT Claims Structure

```json
{
  "sub": "user-uuid-here",
  "iss": "http://localhost:8081",
  "aud": ["smarthire-spa"],
  "exp": 1700000000,
  "iat": 1699999100,
  "jti": "token-uuid",
  "scope": "openid profile email",
  "user_id": "user-uuid-here",
  "email": "john.recruiter@company.com",
  "full_name": "John Smith",
  "tenant_id": "tenant-uuid-here",
  "roles": ["ROLE_RECRUITER"],
  "email_verified": true
}
```

### 5.3 RBAC Roles

| Role | Description | Permissions |
|---|---|---|
| `ROLE_ADMIN` | System administrator | Full access to all services, tenant management, user management |
| `ROLE_HR_MANAGER` | HR Manager | Approve jobs, view all candidates, run reports, manage pipeline templates |
| `ROLE_RECRUITER` | Recruiter | Create/edit job postings, manage candidates, advance pipeline stages |
| `ROLE_INTERVIEWER` | Interviewer | View assigned interviews, submit feedback, view candidate resume |
| `ROLE_CANDIDATE` | Candidate (self-service) | View own profile, upload resume, view application status |
| `ROLE_API_CLIENT` | Machine-to-machine service | Internal service comms (client credentials) |

### 5.4 Endpoint Authorization Matrix

| Endpoint Pattern | Allowed Roles |
|---|---|
| `POST /api/jobs` | ROLE_RECRUITER, ROLE_HR_MANAGER, ROLE_ADMIN |
| `POST /api/jobs/{id}/approve` | ROLE_HR_MANAGER, ROLE_ADMIN |
| `GET /api/jobs` | All authenticated |
| `POST /api/candidates` | ROLE_RECRUITER, ROLE_HR_MANAGER, ROLE_ADMIN |
| `GET /api/candidates/{id}` | ROLE_RECRUITER, ROLE_HR_MANAGER, ROLE_ADMIN, ROLE_INTERVIEWER |
| `POST /api/candidates/{id}/resume` | ROLE_RECRUITER, ROLE_CANDIDATE (own only) |
| `PUT /api/pipelines/entries/{id}/advance` | ROLE_RECRUITER, ROLE_HR_MANAGER |
| `POST /api/pipelines/interviews` | ROLE_RECRUITER, ROLE_HR_MANAGER |
| `POST /api/pipelines/*/feedback` | ROLE_INTERVIEWER, ROLE_HR_MANAGER |
| `GET /api/search/jobs` | All authenticated |
| `GET /api/search/candidates` | ROLE_RECRUITER, ROLE_HR_MANAGER, ROLE_ADMIN |
| `POST /api/ai/score` | ROLE_RECRUITER, ROLE_HR_MANAGER (internal: ROLE_API_CLIENT) |
| `GET /api/notifications` | Own notifications only (by user_id from JWT) |
| All `/actuator/**` endpoints | ROLE_ADMIN only |

### 5.5 Security Headers (API Gateway Global Filter)

```
X-Content-Type-Options: nosniff
X-Frame-Options: DENY
X-XSS-Protection: 0
Strict-Transport-Security: max-age=31536000; includeSubDomains
Content-Security-Policy: default-src 'self'; ...
Referrer-Policy: strict-origin-when-cross-origin
```

### 5.6 Data Isolation (Multi-Tenancy)

- Every JWT contains `tenant_id` claim
- API Gateway propagates `X-Tenant-Id` header to all downstream services
- Every service filters all queries by `tenant_id` automatically via Spring Data `@Filter`
- Cross-tenant data access is prevented at the service layer (not just DB)

---

## 6. Data Flow Diagrams

### 6.1 Job Posting → Search Indexing

```
Recruiter
   │ POST /api/jobs (via Gateway)
   ▼
Job Service
   │ INSERT INTO jobs + INSERT INTO outbox_events (same TX)
   ▼
OutboxPoller (every 500ms)
   │ Publishes JOB_PUBLISHED event to Kafka job.events
   ▼
Kafka (job.events)
   │
   ├──▶ Search Service (search-service-job-consumer)
   │       │ Parse event, upsert into ES smarthire_jobs index
   │       │ Generate embeddings → store in Qdrant job_embeddings
   │       └──▶ Candidate search now returns this job
   │
   └──▶ Notification Service (notification-service-consumer)
           │ Route to notification.events → email.queue
           └──▶ Email to relevant candidate subscribers
```

### 6.2 Candidate Apply → AI Scoring

```
Candidate
   │ POST /api/candidates/{id}/resume
   ▼
Candidate Service
   │ Store resume file, extract text (PDFBox)
   │ INSERT INTO resumes + INSERT INTO outbox_events
   ▼
OutboxPoller
   │ Publishes RESUME_UPLOADED → candidate.events
   ▼
Kafka (candidate.events)
   │
   └──▶ Candidate Service (self — via ai.analysis.requests producer)
           │ Publishes RESUME_ANALYSIS_REQUESTED → ai.analysis.requests
           ▼
        AI Service
           │ Call Gemini Flash API → extract skills, experience, education
           │ Publishes RESUME_ANALYSIS_COMPLETED → ai.analysis.results
           ▼
        Candidate Service (ai-result consumer)
           │ Store result in ai_analysis_results table
           │ Update candidate_skills from AI extraction
           ▼
        Recruiter views candidate — sees AI-enriched profile + score
```

### 6.3 Pipeline Advancement → Notification

```
Recruiter
   │ PUT /api/pipelines/entries/{id}/advance
   ▼
Pipeline Service
   │ UPDATE pipeline_entries.current_stage_id
   │ INSERT INTO stage_transitions
   │ Publish STAGE_ADVANCED → Kafka pipeline.events
   ▼
Kafka (pipeline.events)
   │
   └──▶ Notification Service
           │ Route notification type: STAGE_ADVANCED_NOTIFICATION
           │ Publish to RabbitMQ notification.direct exchange
           │   routing key: notification.email
           ▼
        Email Consumer (email.queue)
           │ Render Thymeleaf template: stage-advanced.html
           └──▶ Send email to candidate: "Congratulations, you advanced to Technical Interview!"
```
