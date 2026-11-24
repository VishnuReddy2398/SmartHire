# SmartHire AI 🚀

![Java 17](https://img.shields.io/badge/Java-17-orange?logo=openjdk&logoColor=white)
![Spring Boot 3.2](https://img.shields.io/badge/Spring%20Boot-3.2.5-brightgreen?logo=springboot&logoColor=white)
![Spring Cloud](https://img.shields.io/badge/Spring%20Cloud-2023.0.1-6db33f?logo=spring&logoColor=white)
![Apache Kafka](https://img.shields.io/badge/Apache%20Kafka-3.7-231f20?logo=apachekafka&logoColor=white)
![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3.13-ff6600?logo=rabbitmq&logoColor=white)
![Elasticsearch](https://img.shields.io/badge/Elasticsearch-8.13-005571?logo=elasticsearch&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169e1?logo=postgresql&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-7-dc382d?logo=redis&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ed?logo=docker&logoColor=white)
![Angular](https://img.shields.io/badge/Angular-17-dd0031?logo=angular&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-blue)

> **SmartHire AI** is a production-grade, cloud-native intelligent recruitment platform built on a microservices architecture. It leverages Apache Kafka for high-throughput event streaming, RabbitMQ for reliable task messaging, Elasticsearch for full-text job/candidate search, Qdrant for semantic vector similarity, and a free-tier AI layer (Gemini Flash + Llama 3.1 via OpenRouter + local Ollama) for resume analysis, candidate scoring, and AI-generated interview questions — all secured with OAuth2 / JWT and deployed via Docker Compose or Kubernetes.

---

## Architecture Overview

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                                    CLIENTS                                             │
│         Angular 17 SPA              Mobile App               Third-party API           │
└──────────────────┬──────────────────────┬───────────────────────────┬─────────────────┘
                   │  HTTPS               │  HTTPS                    │  HTTPS
                   ▼                      ▼                           ▼
┌──────────────────────────────────────────────────────────────────────────────────────┐
│                              API GATEWAY  :8080                                       │
│           (Spring Cloud Gateway + Rate Limiter + JWT Validation + Routing)            │
└───┬────────────┬────────────┬───────────┬───────────┬────────────┬───────────────────┘
    │            │            │           │           │            │
    ▼            ▼            ▼           ▼           ▼            ▼
┌────────┐ ┌─────────┐ ┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────┐
│  AUTH  │ │   JOB   │ │CANDIDATE │ │PIPELINE  │ │  SEARCH  │ │   AI     │ │NOTIF.    │
│SERVICE │ │SERVICE  │ │SERVICE   │ │SERVICE   │ │SERVICE   │ │SERVICE   │ │SERVICE   │
│ :8081  │ │ :8082   │ │ :8083    │ │ :8084    │ │ :8085    │ │ :8086    │ │ :8087    │
│        │ │         │ │          │ │          │ │          │ │          │ │          │
│OAuth2  │ │Job CRUD │ │Resume    │ │Hiring    │ │ES Full-  │ │Gemini    │ │Email/    │
│Auth Srv│ │Approval │ │Upload    │ │Stages    │ │text      │ │Flash     │ │SMS/Push  │
│JWT     │ │Skill Tag│ │Parse     │ │Interview │ │Qdrant    │ │Llama3.1  │ │WebSocket │
│        │ │         │ │AI Score  │ │Schedule  │ │Semantic  │ │Ollama    │ │          │
└───┬────┘ └────┬────┘ └────┬─────┘ └────┬─────┘ └────┬─────┘ └────┬─────┘ └────┬─────┘
    │           │           │            │            │            │            │
    └───────────┴───────────┴────────────┴────────────┘            │            │
                                    │                               │            │
              ┌─────────────────────▼──────────────────────────────▼────────────▼─────┐
              │                  APACHE KAFKA  :9092                                   │
              │   Topics: job-events | candidate-events | pipeline-events |            │
              │           ai-analysis-results | notification-events                    │
              └───────────────────────┬────────────────────────────────────────────────┘
                                      │
              ┌───────────────────────▼────────────────────────────────────────────────┐
              │                  RABBITMQ  :5672 / :15672                              │
              │   Exchanges: email.exchange | sms.exchange | notification.fanout       │
              │   Queues: email.queue | sms.queue | push.queue                         │
              └────────────────────────────────────────────────────────────────────────┘

DATABASES / STORAGE
┌──────────────┐ ┌──────────────┐ ┌──────────────┐ ┌──────────────┐ ┌──────────────┐
│ PostgreSQL16 │ │   Redis 7    │ │Elasticsearch │ │   Qdrant     │ │  File Store  │
│ 6 databases  │ │ Sessions     │ │  8.13 :9200  │ │  :6333       │ │  (S3/Local)  │
│ :5432        │ │ Token Cache  │ │  Job/Cand.   │ │  Vectors     │ │  Resumes     │
│              │ │ Rate Limit   │ │  Index       │ │  Embeddings  │ │              │
└──────────────┘ └──────────────┘ └──────────────┘ └──────────────┘ └──────────────┘
```

---

## Tech Stack

| Layer | Technology | Version | Purpose |
|---|---|---|---|
| **Backend** | Java | 17 | Core language |
| **Backend** | Spring Boot | 3.2.5 | Microservice framework |
| **Backend** | Spring Cloud Gateway | 2023.0.1 | API Gateway, routing, rate limiting |
| **Backend** | Spring Security OAuth2 | 6.x | Authorization Server + Resource Server |
| **Backend** | Spring Data JPA | 3.2.5 | ORM / PostgreSQL access |
| **Backend** | Spring Data Redis | 3.2.5 | Cache, session, rate-limit counters |
| **Backend** | Flyway | 10.x | Database migrations |
| **Backend** | MapStruct | 1.5.5 | DTO ↔ Entity mapping |
| **Backend** | Lombok | 1.18.32 | Boilerplate reduction |
| **Frontend** | Angular | 17 | SPA UI |
| **Frontend** | Angular Material | 17 | UI component library |
| **Frontend** | NgRx | 17 | State management |
| **Messaging** | Apache Kafka | 3.7 | Event streaming (job, candidate, pipeline events) |
| **Messaging** | RabbitMQ | 3.13 | Task queue (email, SMS, push notifications) |
| **Search** | Elasticsearch | 8.13 | Full-text job and candidate search |
| **Search** | Kibana | 8.13 | Search analytics dashboard |
| **AI / Vectors** | Qdrant | latest | Semantic vector similarity search |
| **AI** | Spring AI | 1.0.0-M6 | AI abstraction layer |
| **AI** | Google Gemini Flash 1.5 | free tier | Resume analysis, scoring |
| **AI** | Llama 3.1 (OpenRouter) | free tier | Interview question generation |
| **AI** | Ollama (local) | latest | Local model fallback |
| **Infra** | PostgreSQL | 16 | Primary RDBMS |
| **Infra** | Redis | 7 | Cache / sessions / rate limiting |
| **Infra** | Docker Compose | v2 | Local development orchestration |
| **Infra** | Kubernetes (Helm) | 1.29 | Production deployment |
| **Observability** | Micrometer + Prometheus | 3.x | Metrics |
| **Observability** | Grafana | latest | Dashboards |
| **Observability** | OpenTelemetry | 1.x | Distributed tracing |

---

## Quick Start

### Prerequisites
- Docker Desktop ≥ 4.25
- Java 17 (for local service builds)
- Maven 3.9+
- Node 20+ and npm (for Angular UI)

### 1. Clone & configure environment
```bash
git clone https://github.com/your-org/smarthire.git
cd smarthire
cp infrastructure/docker/.env.example infrastructure/docker/.env
# Edit .env and fill in your API keys (Gemini, OpenRouter)
```

### 2. Start all infrastructure
```bash
cd infrastructure
docker compose up -d
```

### 3. Wait for services to be healthy
```bash
docker compose ps
# All services should show: healthy
```

### 4. Build all microservices
```bash
cd ..
mvn clean package -DskipTests
```

### 5. Run microservices (development mode)
```bash
# In separate terminals or use IntelliJ run configurations:
mvn spring-boot:run -pl auth-service
mvn spring-boot:run -pl api-gateway
mvn spring-boot:run -pl job-service
mvn spring-boot:run -pl candidate-service
mvn spring-boot:run -pl pipeline-service
mvn spring-boot:run -pl search-service
mvn spring-boot:run -pl ai-service
mvn spring-boot:run -pl notification-service
```

### 6. Start Angular UI
```bash
cd frontend
npm install
npm start
# UI available at http://localhost:4200
```

---

## Service Ports

| Service | Port | URL | Notes |
|---|---|---|---|
| **API Gateway** | 8080 | http://localhost:8080 | All client traffic enters here |
| **Auth Service** | 8081 | http://localhost:8081 | OAuth2 Authorization Server |
| **Job Service** | 8082 | http://localhost:8082 | Internal only (via gateway) |
| **Candidate Service** | 8083 | http://localhost:8083 | Internal only (via gateway) |
| **Pipeline Service** | 8084 | http://localhost:8084 | Internal only (via gateway) |
| **Search Service** | 8085 | http://localhost:8085 | Internal only (via gateway) |
| **AI Service** | 8086 | http://localhost:8086 | Internal only (via gateway) |
| **Notification Service** | 8087 | http://localhost:8087 | Internal only (via gateway) |
| **Angular UI** | 4200 | http://localhost:4200 | Frontend dev server |
| **PostgreSQL** | 5432 | localhost:5432 | Primary database |
| **Redis** | 6379 | localhost:6379 | Cache / sessions |
| **Kafka** | 9092 | localhost:9092 | Event broker |
| **Kafka UI** | 8090 | http://localhost:8090 | Kafka management UI |
| **RabbitMQ AMQP** | 5672 | localhost:5672 | AMQP protocol |
| **RabbitMQ Management** | 15672 | http://localhost:15672 | RabbitMQ dashboard |
| **Elasticsearch** | 9200 | http://localhost:9200 | Search engine |
| **Kibana** | 5601 | http://localhost:5601 | Search analytics |
| **Qdrant** | 6333 | http://localhost:6333 | Vector DB REST API |
| **Qdrant gRPC** | 6334 | localhost:6334 | Vector DB gRPC |

---

## Project Structure

```
smarthire/
├── README.md
├── pom.xml                          # Maven parent POM
├── docs/
│   ├── PROJECT_PLAN.md              # Phase-by-phase plan + tech decisions
│   └── ARCHITECTURE.md             # Architecture, Kafka catalog, DB schema, security
├── infrastructure/
│   ├── docker-compose.yml           # Full infrastructure stack
│   ├── docker/
│   │   ├── .env                     # Environment variables
│   │   └── init-postgres.sql        # DB and user initialization
│   └── kubernetes/                  # Helm charts (Phase 4)
├── auth-service/                    # OAuth2 Authorization Server (port 8081)
├── api-gateway/                     # Spring Cloud Gateway (port 8080)
├── job-service/                     # Job posting management (port 8082)
├── candidate-service/               # Candidate & resume management (port 8083)
├── pipeline-service/                # Hiring pipeline & stages (port 8084)
├── search-service/                  # ES + Qdrant search (port 8085)
├── ai-service/                      # AI analysis & scoring (port 8086)
├── notification-service/            # Email/SMS/Push notifications (port 8087)
└── frontend/                        # Angular 17 SPA
```

---

## Documentation

| Document | Description |
|---|---|
| [docs/PROJECT_PLAN.md](docs/PROJECT_PLAN.md) | 4-phase project plan, tech decisions, free AI model setup |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Service catalog, Kafka events, RabbitMQ topology, DB schema, security |

---

## Contributing

1. Fork the repository
2. Create a feature branch: `git checkout -b feature/your-feature`
3. Commit with conventional commits: `git commit -m "feat(job-service): add skill tagging"`
4. Push and open a Pull Request

---

## License

MIT License — see [LICENSE](LICENSE) for details.
