# SmartHire AI — Complete Repository, Azure Deployment, Security & DevOps Handbook

This master handbook explains:
1. **Every folder and file in the repository** and what it does
2. **Tools to install locally** before deploying
3. **Git branching & code promotion (`feature -> develop -> qa -> preprod -> main`)**
4. **Zero-to-Live Azure Cloud Deployment ($200 Free Credit + Namecheap `finbudi.com` + Gemini Free Tier)**
5. **How to manage & share API keys/secrets safely**
6. **SSL/TLS certificates (`HTTPS` via free Let's Encrypt — no paid SSL needed)**
7. **How your app stays protected against external cyber threats**
8. **How to pause or delete everything cleanly so you pay $0**

---

## 1. Complete Repository Folder & File Structure

### Root Directory (`/`)
- `pom.xml`: Parent Maven POM defining Java 17, Spring Boot `3.2.5`, Spring Cloud `2023.0.1`, Spring AI `1.0.0-M6`, Surefire/Failsafe test plugins, and **JaCoCo >= 80% line coverage enforcement** during `verify`.
- `mvnw`, `mvnw.cmd`, `.mvn/`: Maven Wrapper so builds work identically across laptops and CI/CD agents without pre-installing Maven globally.
- `lombok.config`: Enables clean constructor/annotation generation across modules.
- `azure-pipelines.yml`: **6-stage Azure DevOps CI/CD pipeline** (`Build_And_Test` -> `Push_To_ACR` -> `Deploy_Dev` -> `Deploy_QA` -> `Deploy_PreProd` -> `Deploy_Prod` with approval gates).
- `.github/workflows/ci-cd.yml`: GitHub Actions CI build, test, Angular build, Docker build test, and Helm lint workflow.
- `.github/workflows/azure-cd.yml`: Multi-branch GitHub Actions workflow pushing to ACR and deploying `dev`, `qa`, `preprod`, and `prod` on AKS.
- `README.md`: Project summary and quickstart entry point.

### Microservices (`auth`, `api-gateway`, `job`, `candidate`, `pipeline`, `notification`, `search`, `ai`)
Each microservice follows standard Maven layout (`Dockerfile`, `pom.xml`, `src/main/java`, `src/main/resources/application.yml`, `application-prod.yml`, optional `db/migration/*.sql`, and `src/test`):
- `api-gateway/` (`:8080`): Spring Cloud Gateway (WebFlux + Netty). Strips spoofed identity headers, verifies JWTs against Redis logout blacklist (`blacklist:<jwt>`), enforces Redis rate limits (`auth`, `search`, `ai`), applies CORS (`CORS_ALLOWED_ORIGINS`), and guards `/api/ai/**` with Resilience4j `aiCircuitBreaker`.
- `auth-service/` (`:8081`, DB `smarthire_auth`, Flyway `V1__init_auth.sql`): Registration, BCrypt login, account lockout tracking in Redis, login audit history, short-lived HS256 JWT issuance (`jti`, `sub`, `role`, `email`), and **Refresh Token Rotation with replay family revocation**.
- `job-service/` (`:8082`, DB `smarthire_job`, Flyway `V1__init_jobs.sql`): Job creation, publishing, closing, owner/`ADMIN` RBAC on non-`ACTIVE` jobs, and transactional **OutboxPublisher** relaying `job.created`, `job.published`, and `job.closed` events to Kafka.
- `candidate-service/` (`:8083`, DB `smarthire_candidate`, Flyway `V1__init_candidates.sql`): Candidate profiles, profile visibility enforcement (`PUBLIC`, `RECRUITER_ONLY`, `PRIVATE`), `.pdf`/`.docx`/`.doc` resume upload with magic-byte & path-traversal validation, orphan rollback on DB failure, Kafka emission (`candidate.resume.uploaded`, `candidate.profile.updated`), and consumer for `ai.resume.parsed`.
- `pipeline-service/` (`:8084`, DB `smarthire_pipeline`, Flyway `V1__init_pipeline.sql`, `V2__add_candidate_email.sql`): Application workflow & Saga orchestrator (`PipelineSagaService`), strict state machine transitions, `inbox_events` deduplication for `ai.match.completed`, and `PipelineOutboxPublisher` relaying `application.*` events to Kafka.
- `notification-service/` (`:8085`, DB `smarthire_notification`, Flyway `V1__init_notifications.sql`, `V2__notif_composite_index.sql`): Consumes `application.*` Kafka events, saves In-App notifications in Postgres, queues email notifications onto RabbitMQ (`notification.direct` -> `email.queue` -> `notification.dlq`), and exposes notification history & mark-read APIs.
- `search-service/` (`:8086`): Consumes `job.*` and `candidate.profile.updated` Kafka events to maintain CQRS read indices in Elasticsearch (`smarthire_jobs`, `smarthire_candidates`), exposing fast keyword/autocomplete/filter endpoints.
- `ai-service/` (`:8087`): Multi-provider LLM client (`AiConfig` + `AiProviderProperties` auto-selecting OpenAI, Google Gemini, OpenRouter, or Local Ollama/vLLM/LM Studio), PDFBox + XXE-hardened StAX `.docx` + Tika resume text extraction (`ResumeParserService`), JD enrichment, application AI fit scoring (`ApplicationCreatedKafkaConsumer` hydrating live Job & Candidate context via `RestClient`), and RAG-grounded Recruiter Chat (`RecruiterAgent` querying `search-service`).

### Frontend (`frontend/`)
- `Dockerfile`: Multi-stage build compiling Angular 17 into static assets served by **unprivileged Nginx** (`nginxinc/nginx-unprivileged:1.25-alpine`, port `8080`).
- `nginx.conf`: Security headers (`CSP`, `X-Frame-Options`, `nosniff`), 12MB upload cap, SPA fallback (`index.html`), and `/api/` reverse proxy to `api-gateway:8080`.
- `angular.json`, `package.json`, `tsconfig*.json`: Angular 17 Material workspace config & dependencies.
- `src/environments/environment.ts` & `environment.prod.ts`: Uses relative `apiUrl: '/api'` so UI & API run cleanly on the same domain.
- `src/proxy.conf.json`: Proxies `/api` -> `http://localhost:8080` during `npm start` local Angular dev.
- `src/app/core/`: Auth service, single-flight 401 token-refresh `authInterceptor`, route guards, and TypeScript models.
- `src/app/features/`: Login/Register, Home, Public Jobs & Job Details, Candidate Profile & Resume Upload, Recruiter Job Create, Kanban Pipeline (`pipeline-kanban.component.ts`), and Recruiter AI Chat.

### Infrastructure (`infrastructure/`)
- `docker-compose.yml`: Local containerized setup for Postgres 16, Redis 7, Apache Kafka 3.7.1 (KRaft), RabbitMQ 3.13, Elasticsearch 8.13, optional `tools` profile (`kafka-ui`, `kibana`, `qdrant`), and `--profile app` for all 8 Java services + Nginx frontend.
- `docker/`: `.env.example`, `.env` (gitignored — holds your local keys), `init-postgres.sql`, `rabbitmq.conf`, `rabbitmq-definitions.json`.
- `terraform/`: AWS reference Terraform (`main.tf`, `variables.tf`, `outputs.tf`).
- `terraform-azure/`: **Azure Terraform stack** (`providers.tf`, `variables.tf`, `network.tf`, `main.tf`, `outputs.tf`, `terraform.tfvars.example`) creating Resource Group, Hub & Spoke VNets, VNet Peering, NSG Firewalls, ACR, RBAC Key Vault, AKS (`Free` tier), optional Postgres Flexible Server, and `$150` Budget Alert.
- `kubernetes/`:
  - `cert-manager-issuer.yaml`: Free Let's Encrypt HTTPS TLS issuers (`letsencrypt-prod`, `letsencrypt-staging`).
  - `infra-dependencies.yaml`: Cost-saving single-replica Postgres, Redis, Kafka KRaft, RabbitMQ, and Elasticsearch inside AKS for `$200` trial learning.
  - `helm/smarthire/`: Umbrella Helm chart (`Chart.yaml`, `values.yaml`, `values-dev.yaml`, `values-qa.yaml`, `values-preprod.yaml`, `values-prod.yaml`) and templates (`deployments.yaml`, `services.yaml`, `configmap.yaml`, `secrets.yaml`, `azure-secretproviderclass.yaml`, `ingress.yaml`, `networkpolicy.yaml`, `hpa.yaml`, `pdb.yaml`, `pvc.yaml`, `db-init-job.yaml`).
- `scripts/`:
  - `azure-setup-secrets-and-ingress.sh`: Populates Azure Key Vault, installs `ingress-nginx` + `cert-manager`, prints Public IP for Namecheap DNS.
  - `azure-cost-control.sh`: `stop` / `start` / `destroy` controls for `$200` credit protection.

### Documentation (`docs/`)
- `COMPLETE_PROJECT_AND_AZURE_HANDBOOK.md` (this file)
- `AZURE_PRODUCTION_GUIDE.md`: Concise Azure deployment & Dev vs DevOps vs Cloud ownership guide.
- `TECHNICAL_GUIDE.md`: Runtime architecture, Kafka/RabbitMQ contracts, flows, and local Compose runbook.
- `ARCHITECTURE.md`, `GETTING_STARTED.md`, `PROJECT_PLAN.md`: Baseline reference docs.
- `diagrams/*.svg`: Vector architecture & workflow diagrams (`architecture-topology.svg`, `resume-parsing-flow.svg`, `application-saga-flow.svg`, `azure-architecture.svg`).

---

## 2. Tools You Need to Install Before Starting

On **macOS** (with Homebrew installed), install the cloud/DevOps CLI toolkit once:

```bash
# 1. Core DevOps & Azure tools
brew install git azure-cli terraform kubectl helm

# 2. Verify installations
git --version
az version
terraform -version
kubectl version --client
helm version
docker --version    # Docker Desktop (already installed & running on your Mac)
```

- **Local Java/Node builds (already installed):** Java 17+, Node.js 20+ (used for local dev/testing; CI builds in cloud agents).
- **Nothing needs to be bought:** Docker Hub pulls, Let's Encrypt TLS, Azure DevOps Free tier / GitHub Free, Google Gemini Free tier (`aistudio.google.com`), and Azure `$200` Trial Credit are all `$0`.

---

## 3. Git Branching & Promotion Workflow (Step by Step)

Your local repository already has the 4 standard environment branches created:
- `develop` -> **Dev Environment** (`dev.smarthire.finbudi.com`)
- `qa` -> **QA Environment** (`qa.smarthire.finbudi.com`)
- `preprod` -> **Pre-Prod / UAT Environment** (`preprod.smarthire.finbudi.com`, Approval Gate)
- `main` -> **Production Environment** (`smarthire.finbudi.com`, Manual Approval Gate)

### How Daily Code Promotion Works in a Real Company

1. **Create a remote repo** on GitHub or Azure DevOps Repos, connect it, and push all 4 branches once:
   ```bash
   cd /Users/vishnureddy/Documents/Ai/smarthire
   git remote add origin <YOUR_REPO_URL>
   git push -u origin main develop qa preprod
   ```
2. **Never code directly on `main`, `preprod`, or `qa`.** Always branch off `develop`:
   ```bash
   git checkout develop
   git pull origin develop
   git checkout -b feature/improve-ai-matching
   # make edits + tests -> commit
   git push -u origin feature/improve-ai-matching
   ```
3. **Promote `feature/* -> develop` (Dev):**
   - Open Pull Request from `feature/improve-ai-matching` into `develop`.
   - CI runs `./mvnw clean verify`, Angular build, and `helm lint`.
   - Merge -> pipeline automatically builds images -> pushes to ACR -> deploys to **`smarthire-dev`** (`https://dev.smarthire.finbudi.com`).
4. **Promote `develop -> qa` (QA Testing):**
   - Open PR from `develop` -> `qa` and merge.
   - Pipeline deploys to **`smarthire-qa`** (`https://qa.smarthire.finbudi.com`) and runs QA smoke checks.
5. **Promote `qa -> preprod` (UAT / Staging):**
   - Open PR from `qa` -> `preprod` and merge.
   - Pipeline builds & pauses at the `smarthire-preprod` **Approval Gate**. Approve -> deploys **`https://preprod.smarthire.finbudi.com`**.
6. **Promote `preprod -> main` (Production):**
   - Open PR from `preprod` -> `main` (require 1+ reviewer approval in Branch Protection rules).
   - Merge -> Pipeline runs CI, pushes immutable image tag to ACR, then **PAUSES** before `Deploy_Prod`. Release owner inspects Pre-Prod, clicks **Approve** -> zero-downtime rolling rollout onto **`https://smarthire.finbudi.com`**.

---

## 4. Zero-to-Live Azure Cloud Setup (Every Small Step)

### Step A: Create Your Free Azure Account ($200 Credit)
1. Go to [azure.microsoft.com/free](https://azure.microsoft.com/free) -> **Start free**.
2. Sign in with Microsoft/GitHub account and complete phone + card identity verification.
   - **Important:** Azure gives **$200 credit for 30 days**. Your card is **never auto-charged** when the `$200` runs out unless you explicitly click "Upgrade to Pay-As-You-Go" inside the portal.
3. Log in from your terminal:
   ```bash
   az login
   az account list -o table
   ```

### Step B: Get Your Free Google Gemini API Key
1. Visit [Google AI Studio](https://aistudio.google.com/apikey).
2. Click **Create API key** -> pick/create a project -> copy the key (`AIza...`).
3. Keep it safe (we use free Flash models: `gemini-2.5-flash` / `gemini-2.0-flash`, configured via `AI_PROVIDER=auto` and `AI_MODEL=gemini-2.5-flash`).

### Step C: Provision Azure Networking, Firewalls, ACR, Key Vault & AKS
```bash
cd /Users/vishnureddy/Documents/Ai/smarthire/infrastructure/terraform-azure
cp terraform.tfvars.example terraform.tfvars
```
Open `terraform.tfvars` and set `budget_alert_email = "your-email@example.com"` (keep `enable_azure_firewall = false` and `enable_managed_postgres = false` so your `$200` lasts weeks!). Wait: if your trial subscription restricts `Standard_B2ms` in `centralindia`, change `location` to `eastus` or `southeastasia` or `aks_vm_size` to `Standard_D2s_v3`.
```bash
terraform init
terraform plan -out=tfplan
terraform apply tfplan
```
This builds:
- `rg-smarthire-prod` Resource Group
- Hub VNet (`10.10.0.0/16`) <-> Spoke VNet (`10.20.0.0/16`) via **VNet Peering**
- Subnets (`snet-ingress`, `snet-aks-nodes`, `snet-data`) protected by **NSG firewalls**
- **ACR**, **RBAC Azure Key Vault**, **AKS cluster** (`Free` control plane + Azure CNI NetworkPolicy + Key Vault CSI driver), and **`$150` Budget Alert**.

Write down the outputs printed (`resource_group_name`, `aks_cluster_name`, `acr_name`, `acr_login_server`, `key_vault_name`, `aks_kv_csi_client_id`, `tenant_id`).

### Step D: Seed Azure Key Vault & Install Ingress + Free TLS (`cert-manager`)
```bash
cd /Users/vishnureddy/Documents/Ai/smarthire
./infrastructure/scripts/azure-setup-secrets-and-ingress.sh \
  <resource_group_name> <aks_cluster_name> <key_vault_name>
```
When prompted:
- Enter strong passwords for Postgres, Redis, and RabbitMQ (no `"` or `$` issues — avoid spaces).
- Paste your **Gemini Free API key (`AIza...`)** when prompted for `GEMINI_API_KEY`.
- Leave `MAIL_USERNAME` / `MAIL_PASSWORD` blank for now unless you want to hook Gmail/SendGrid SMTP.

Copy the **Public LoadBalancer IP** printed at the end (if it says `PENDING`, wait 30s and run `kubectl get svc ingress-nginx-controller -n ingress-nginx`).

### Step E: Configure Namecheap Domain (`finbudi.com`)
1. Log into **Namecheap -> Domain List -> Manage (`finbudi.com`) -> Advanced DNS**.
2. Remove any conflicting URL Redirect/CNAME for `smarthire` if present, and add 4 **A Records** pointing to `<PUBLIC_LOADBALANCER_IP>`:
   - Host: `smarthire` -> `<PUBLIC_LOADBALANCER_IP>` (`https://smarthire.finbudi.com`)
   - Host: `dev.smarthire` -> `<PUBLIC_LOADBALANCER_IP>` (`https://dev.smarthire.finbudi.com`)
   - Host: `qa.smarthire` -> `<PUBLIC_LOADBALANCER_IP>` (`https://qa.smarthire.finbudi.com`)
   - Host: `preprod.smarthire` -> `<PUBLIC_LOADBALANCER_IP>` (`https://preprod.smarthire.finbudi.com`)
3. Wait ~3 minutes, then verify: `nslookup smarthire.finbudi.com`.

### Step F: Deploy In-Cluster Stateful Dependencies & Initialize Databases
For each namespace you use (e.g., `smarthire-dev`, `smarthire-prod`):
```bash
kubectl create namespace smarthire-dev
kubectl apply -n smarthire-dev -f infrastructure/kubernetes/infra-dependencies.yaml
```
*(Wait until `postgres-service`, `redis-service`, `kafka-service`, `rabbitmq-service`, and `elasticsearch-service` pods are `Running` after the Helm deploy syncs `smarthire-secrets` from Key Vault — or on first deploy add `--set dependencies.postgresInit.enabled=true` on Helm so `db-init-job` creates all 5 databases automatically.)*

### Step G: Configure Azure DevOps Multi-Stage Pipeline & Approvals
1. Go to [dev.azure.com](https://dev.azure.com) (free tier gives 1,800 CI/CD minutes/month), create project `SmartHire`, import/connect your repo.
2. **Project Settings -> Service connections -> New -> Azure Resource Manager** (select your subscription and `rg-smarthire-prod`), name it `azure-smarthire-sc`, and check **"Grant access permission to all pipelines"**.
3. Give that service connection's identity permission to push to ACR (`AcrPush`) and deploy to AKS (`Azure Kubernetes Service Cluster User Role`) inside Azure Portal IAM (or via CLI).
4. **Pipelines -> Library -> + Variable group** -> name it **`smarthire-azure-vars`** and add the 8 Terraform outputs (`AZURE_SERVICE_CONNECTION`, `AZURE_RESOURCE_GROUP`, `AKS_CLUSTER_NAME`, `ACR_NAME`, `ACR_LOGIN_SERVER`, `KEY_VAULT_NAME`, `TENANT_ID`, `AKS_KV_CLIENT_ID`).
5. **Pipelines -> Environments** -> create `smarthire-dev`, `smarthire-qa`, `smarthire-preprod`, and `smarthire-prod`.
   - Open `smarthire-preprod` & `smarthire-prod` -> **⋮ -> Approvals and checks -> + -> Approvals** -> add yourself!
6. **Pipelines -> New Pipeline** -> pick `azure-pipelines.yml` -> **Run**!

---

## 5. How Should I Store & Share Keys Safely?

- **NEVER** commit `.env`, `terraform.tfvars`, or real `AIza...` / `sk-...` keys to Git, screenshots, or chat logs.
- **In Local Development:** Keys stay exclusively inside `infrastructure/docker/.env` (gitignored by `.gitignore`).
- **In Cloud Runtime (AKS):** Keys live inside **Azure Key Vault** (`kv-smarthire-*`) with RBAC enabled. Pods never see raw credentials in Helm YAML — the **AKS Secrets Store CSI Driver** pulls secrets via Managed Identity at pod start.
- **In CI/CD Pipelines:** Azure credentials & cluster identifiers live inside encrypted **Azure DevOps Variable Groups** / **GitHub Encrypted Secrets**.
- **If Sharing With a Teammate:**
  1. **Best enterprise way:** Give the teammate's Azure AD account RBAC access to `Key Vault Secrets User` in Azure Key Vault (no copying keys over chat!).
  2. **For local `.env` sharing:** Use an encrypted password manager shared vault (1Password, Bitwarden Send, HashiCorp Vault) with expiring links — never WhatsApp/Email/Slack plain text.
  3. **Gemini Key Isolation:** Generate one separate Gemini API key per environment/developer in Google AI Studio so you can revoke one key immediately without breaking production.

---

## 6. Do I Need to Buy an SSL Certificate?

**No — $0 SSL/TLS is automated cleanly:**
1. [azure-setup-secrets-and-ingress.sh](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/scripts/azure-setup-secrets-and-ingress.sh) installs **`cert-manager`** inside AKS and applies [cert-manager-issuer.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/cert-manager-issuer.yaml) (`letsencrypt-prod`).
2. [ingress.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/templates/ingress.yaml) has `cert-manager.io/cluster-issuer: letsencrypt-prod` and `tls.enabled: true`.
3. Once Namecheap DNS (`smarthire.finbudi.com`, etc.) points to the NGINX Ingress LoadBalancer IP, `cert-manager` solves the HTTP-01 challenge on port 80, obtains a browser-trusted TLS certificate from Let's Encrypt automatically, stores it in the TLS Secret (`smarthire-prod-tls`, etc.), and renews it before expiry.
4. *(Make sure you keep port `80` open alongside `443` in `nsg-ingress` — already done in `network.tf` — because Let's Encrypt needs HTTP-01 verification on port `80` before redirecting traffic to HTTPS `443`.)*

---

## 7. How Your App Stays Protected Against External Threats

SmartHire implements **7 layers of defense-in-depth**:

1. **Perimeter & Subnet Firewalls (`network.tf`)**:
   - `nsg-ingress` allows ONLY TCP `443`/`80` from the internet and drops everything else (`DenyAllOtherInbound`).
   - `nsg-data` blocks the internet completely and allows DB/broker ports (`5432`, `6379`, `9092`, `5672`, `9200`) **only** from the AKS node CIDR (`10.20.0.0/20`).
2. **TLS + Browser Security Headers (`ingress.yaml`, `nginx.conf`)**:
   - HTTPS everywhere via Let's Encrypt; Nginx enforces `Content-Security-Policy`, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy`, and `12m` request body limits.
3. **Edge Rate Limiting & Anti-Spoofing (`api-gateway`)**:
   - Redis token buckets throttle brute-force/scraping bursts (`10 req/s` on `/api/auth/**` and `/api/ai/**`, `50 req/s` on `/api/search/**`).
   - Gateway strips any forged `X-User-Id`/`X-User-Role`/`X-User-Email` headers sent by attackers and validates JWTs against Redis logout blacklists.
4. **Zero-Trust Internal Pod Isolation (`networkpolicy.yaml` + Microservice Security)**:
   - Every microservice independently validates the signed HS256 JWT (`>= 256-bit` secret) and resolves identity from verified `JwtAuthenticationToken` claims.
   - Kubernetes `NetworkPolicy` ensures external traffic cannot bypass `api-gateway` to call internal microservices directly.
   - `AuthService` includes brute-force Redis lockout + Refresh Token Rotation replay detection (`revokeAllByUserId`).
5. **Input, Upload & File-System Security (`candidate-service`, `ai-service`, `job-service`)**:
   - Bean Validation (`@Size`, `@Min`, `@Max`, `@Email`) on DTOs + CRLF header validation on `CorrelationIdFilter`.
   - Resume uploads verify actual file magic bytes (`%PDF`, `PK..`, OLE2), confine writes under canonical `RESUME_STORAGE_DIR` (preventing path traversal), and parse `.docx` XML using **XXE-disabled `XMLInputFactory`**.
   - Non-owner `DRAFT`/`CLOSED` job reads and `PRIVATE`/`RECRUITER_ONLY` profiles enforce RBAC/ownership checks.
6. **Least-Privilege Containers & Secrets (`Dockerfile`, `deployments.yaml`, Key Vault)**:
   - All containers run as **non-root UIDs** (`10001` / `101`) with `allowPrivilegeEscalation: false` and `capabilities.drop: [ALL]`.
   - Zero secrets stored in Git; Key Vault RBAC + `AcrPull` Managed Identity eliminate hardcoded cloud credentials.
7. **AI Resilience (`ai-service`, `api-gateway`)**:
   - Prompt length caps, injection sanitization, bounded downstream timeouts (`2s`/`3s`/`25s`), and Resilience4j circuit breaking prevent LLM latency spikes from crashing the platform.

---

## 8. Stopping & Deleting Everything Cleanly (Zero Charge Guarantee)

- **When pausing between study sessions (`$0/hr` VM compute):**
  ```bash
  ./infrastructure/scripts/azure-cost-control.sh stop rg-smarthire-prod aks-smarthire-prod
  ```
- **When resuming later:**
  ```bash
  ./infrastructure/scripts/azure-cost-control.sh start rg-smarthire-prod aks-smarthire-prod
  ```
- **When finished learning (wipe everything cleanly):**
  ```bash
  ./infrastructure/scripts/azure-cost-control.sh destroy rg-smarthire-prod
  ```
  Verify inside **Azure Portal -> Resource groups** that `rg-smarthire-prod` is gone.

---

## 9. Deploying & Rolling Back Each Service Independently (Enterprise Pattern)

Each of the 9 services has its own `helm-values.yaml` and path-filtered `azure-pipeline.yml` (backed by [service-pipeline.yml](file:///Users/vishnureddy/Documents/Ai/smarthire/.azure/templates/service-pipeline.yml) and [smarthire-service](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire-service)), while shared config/Vault/PVC/Ingress live in [smarthire-platform](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire-platform):

- **Change only `job-service/**`:** Only `job-service` runs Maven Verify, builds & pushes `job-service:<tag>` to ACR, and runs `helm upgrade --install job-service ...` in AKS. The other 8 services keep running untouched with zero pod restarts.
- **Deploy one service manually:** In Azure DevOps pick `targetService: job-service`, or in GitHub Actions click **Run workflow -> target_service -> job-service**.
- **Independent rollback (`<15s`):**
  ```bash
  helm history job-service -n smarthire-prod
  helm rollback job-service 1 -n smarthire-prod
  ```
