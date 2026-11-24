# 🚀 Getting Started with SmartHire AI

Welcome to **SmartHire AI** — the complete end-to-end recruitment intelligence platform built with Java 17, Spring Boot 3, Kafka, RabbitMQ, Elasticsearch, Spring AI (Gemini Flash & OpenRouter free tier), Redis, PostgreSQL, and Angular 17.

---

## 📋 Prerequisites

Before running the project locally, ensure you have:
1. **Java 17 or 21** (`java -version`)
2. **Maven 3.9+** (`mvn -v`)
3. **Docker & Docker Compose** (`docker compose version`)
4. **Node.js 18+ & npm** (`node -v`)
5. **Git**

---

## 🆓 Free AI API Keys (Zero Cost)

SmartHire AI is engineered to run with **zero API costs** during development:

1. **Google Gemini 1.5 Flash (Free Tier)**:
   - Visit [Google AI Studio](https://aistudio.google.com/)
   - Click **Get API key** (allows 1,500 requests/day for free)
   - Export in terminal:
     ```bash
     export GEMINI_API_KEY="your-gemini-key"
     ```

2. **OpenRouter (Free Tier - Llama 3.1 & Mistral)**:
   - Visit [OpenRouter](https://openrouter.ai/)
   - Sign up and generate an API key
   - Export in terminal:
     ```bash
     export OPENROUTER_API_KEY="your-openrouter-key"
     ```

3. **Ollama (Optional Local Offline LLM)**:
   - Install Ollama from [ollama.com](https://ollama.com/)
   - Run: `ollama run llama3.2`

---

## 🐳 Step 1: Start Infrastructure with Docker Compose

All databases, message brokers, search engines, and vector stores are orchestrated via Docker Compose:

```bash
cd infrastructure
docker compose up -d
```

Verify that all 7 containers are healthy:
```bash
docker compose ps
```

| Container | Service | Port | UI / Dashboard |
|---|---|---|---|
| `smarthire-postgres` | PostgreSQL 16 | `5432` | 8 isolated databases initialized automatically |
| `smarthire-redis` | Redis 7 | `6379` | In-memory cache & rate limiter |
| `smarthire-kafka` | Apache Kafka 3.7 | `9092` | Event streaming broker |
| `smarthire-rabbitmq` | RabbitMQ 3.13 | `5672` | Management UI: [http://localhost:15672](http://localhost:15672) (guest/guest) |
| `smarthire-elasticsearch` | Elasticsearch 8.13 | `9200` | REST search cluster |
| `smarthire-kibana` | Kibana 8.13 | `5601` | [http://localhost:5601](http://localhost:5601) |
| `smarthire-qdrant` | Qdrant Vector DB | `6333 / 6334` | [http://localhost:6333/dashboard](http://localhost:6333/dashboard) |

---

## 🛠️ Step 2: Build the Parent Maven Project

From the project root:

```bash
cd /Users/vishnureddy/Documents/Ai/smarthire
mvn clean install -DskipTests
```

---

## 🏃 Step 3: Launch Microservices

You can start the services in separate terminal tabs (or via your IDE run dashboard):

### 1. API Gateway (Port 8080)
```bash
cd api-gateway
mvn spring-boot:run
```

### 2. Auth Service (Port 8081)
```bash
cd auth-service
mvn spring-boot:run
```

### 3. Job Service (Port 8082)
```bash
cd job-service
mvn spring-boot:run
```

### 4. Candidate Service (Port 8083)
```bash
cd candidate-service
mvn spring-boot:run
```

### 5. Pipeline Service (Port 8084)
```bash
cd pipeline-service
mvn spring-boot:run
```

### 6. Notification Service (Port 8085)
```bash
cd notification-service
mvn spring-boot:run
```

### 7. Search Service (Port 8086)
```bash
cd search-service
mvn spring-boot:run
```

### 8. AI Service (Port 8087)
```bash
cd ai-service
mvn spring-boot:run
```

---

## 🌐 Step 4: Run the Angular 17 Frontend

```bash
cd /Users/vishnureddy/Documents/Ai/smarthire/frontend
npm install
npm start
```

Open your browser at **[http://localhost:4200](http://localhost:4200)**.
All requests to `/api/*` are automatically proxied to the API Gateway at port `8080`.

---

## 🧪 Step 5: Verify Key End-to-End Scenarios

### 1. Register & Obtain JWT Token
```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{
    "email": "recruiter@techcorp.de",
    "password": "SecurePassword123!",
    "firstName": "Anna",
    "lastName": "Mueller",
    "role": "RECRUITER"
  }'
```

### 2. Post a Job (Triggers Transactional Outbox → Kafka `job.created`)
```bash
curl -X POST http://localhost:8080/api/jobs \
  -H "Content-Type: application/json" \
  -H "X-User-Id: <user-id-from-auth>" \
  -d '{
    "title": "Senior Java Backend Engineer",
    "description": "Building high-throughput microservices using Spring Boot, Kafka, and Kubernetes.",
    "requiredSkills": ["Java 17", "Spring Boot", "Kafka", "PostgreSQL"],
    "location": "Munich, Germany",
    "jobType": "FULL_TIME",
    "salaryMin": 90000,
    "salaryMax": 110000,
    "currency": "EUR"
  }'
```

### 3. Search Jobs via Elasticsearch Full-Text & Fuzzy Query
```bash
curl "http://localhost:8080/api/search/jobs?q=Java%20Kafka&location=Munich"
```

### 4. Recruiter AI Assistant Chat
```bash
curl -X POST http://localhost:8080/api/ai/chat \
  -H "Content-Type: application/json" \
  -d '{
    "conversationId": "test-session-1",
    "query": "Find Java developers with 5+ years experience who know Kafka Saga pattern and are open to relocation"
  }'
```

---

## 📁 Repository Structure Overview

```
smarthire/
├── README.md                      # Project overview & architectural highlights
├── pom.xml                        # Maven Parent POM (Spring Boot 3.2.5, Spring Cloud, Spring AI)
├── docs/
│   ├── ARCHITECTURE.md            # Microservices & event topology specification
│   ├── PROJECT_PLAN.md            # 4-Phase implementation plan & engineering rationale
│   └── GETTING_STARTED.md         # This execution manual
├── infrastructure/
│   ├── docker-compose.yml         # Postgres, Redis, Kafka, RabbitMQ, Elasticsearch, Qdrant
│   └── docker/
│       ├── .env                   # Environment variables
│       └── init-postgres.sql      # Multi-database init script
├── api-gateway/                   # Spring Cloud Gateway (Rate limiting, CORS, JWT claims)
├── auth-service/                  # OAuth2 Authorization Server & JWT Provider
├── job-service/                   # Job Lifecycle with Transactional Outbox
├── candidate-service/             # Candidate Profiles & async Kafka resume ingestion
├── pipeline-service/              # Saga Orchestrator for Application lifecycle
├── notification-service/          # RabbitMQ Task Queues & Multi-channel notifications
├── search-service/                # Elasticsearch full-text & faceted search
├── ai-service/                    # Spring AI with Gemini Flash, OpenRouter & Qdrant RAG
└── frontend/                      # Angular 17 SPA with Material, Signals, and RxJS
```
