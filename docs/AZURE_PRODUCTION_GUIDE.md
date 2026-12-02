# SmartHire AI — Azure Cloud ($200 Free Credit), Multi-Stage CI/CD & Production Deployment Guide

This guide explains how to deploy **SmartHire AI** on Microsoft Azure using your **$200 Free Trial Credit**, connect your Namecheap domain **`finbudi.com`** (`smarthire.finbudi.com`), operate a real 4-environment CI/CD promotion pipeline (`dev -> qa -> preprod -> prod`), safely stop/destroy resources so you never get surprise bills, and understand what **Dev vs DevOps vs Cloud/Security teams** own in a real enterprise.

---

## 1. Azure Cloud Architecture Overview

![SmartHire AI on Azure Architecture](diagrams/azure-architecture.svg)

### Cloud Service Mapping (AWS -> Azure Equivalents Used Here)

| Concept | AWS Name | Azure Implementation in This Repo | File Location |
|---|---|---|---|
| Managed Kubernetes | EKS | **AKS (Azure Kubernetes Service)** (`Free` control plane, `Standard_B2ms` nodes) | [main.tf](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/terraform-azure/main.tf) |
| Private Docker Registry | ECR | **ACR (Azure Container Registry)** (`AcrPull` via Managed Identity) | [main.tf](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/terraform-azure/main.tf) |
| Secrets Management | Secrets Manager | **Azure Key Vault (RBAC)** + AKS **Secrets Store CSI Provider** | [azure-secretproviderclass.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/templates/azure-secretproviderclass.yaml) |
| Virtual Network & Peering | VPC + Subnets + VPC Peering | **Hub VNet (`10.10.0.0/16`) <-> Bidirectional VNet Peering <-> Spoke VNet (`10.20.0.0/16`)** | [network.tf](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/terraform-azure/network.tf) |
| Subnet Firewalls | Security Groups / NACLs | **NSGs (`nsg-ingress`, `nsg-aks`, `nsg-data`) + Azure CNI `NetworkPolicy`** + Optional Hub Firewall | [network.tf](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/terraform-azure/network.tf), [networkpolicy.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/templates/networkpolicy.yaml) |
| Multi-Stage CI/CD | CodePipeline / GitHub Actions | **Azure Pipelines YAML** (`azure-pipelines.yml`) & **GitHub CD** (`azure-cd.yml`) | [azure-pipelines.yml](file:///Users/vishnureddy/Documents/Ai/smarthire/azure-pipelines.yml) |

---

## 2. How the $200 Azure Free Credit & Auto-Stop Protection Work

1. **Zero surprise credit-card billing on Free Trial:** When you sign up for Azure's 30-day **$200 Free Credit**, Azure places a spending limit so **your card is NOT charged automatically** unless you explicitly click "Upgrade to Pay-As-You-Go". When `$200` is used up or 30 days expires, Azure disables/stops the trial resources automatically.
2. **Real cost management built into the Terraform & scripts:**
   - **Budget Alert (`$150` cap):** [main.tf](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/terraform-azure/main.tf) configures `azurerm_consumption_budget_resource_group` to email you at **50% ($75)**, **80% ($120)**, and **100% ($150)**.
   - **Expensive enterprise add-ons are toggled OFF by default:**
     - `enable_azure_firewall = false` (Managed Azure Firewall costs ~$900/mo — we enforce Layer-4 firewall rules using free Azure **NSGs** + Kubernetes **Azure CNI NetworkPolicy** instead, while keeping `AzureFirewallSubnet` ready to toggle `true`).
     - `enable_managed_postgres = false` (use [infra-dependencies.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/infra-dependencies.yaml) in-cluster Postgres/Redis/Kafka/RabbitMQ/ES during learning; toggle `true` to use private `snet-data` Azure Database for PostgreSQL Flexible Server).
     - `aks_min_nodes = 1`, `aks_vm_size = "Standard_B2ms"` (~$60–$70/mo if left running 24/7, or ~$2/day).
   - **Pause compute when not practicing (`$0/hr` VM cost):**
     ```bash
     ./infrastructure/scripts/azure-cost-control.sh stop  rg-smarthire-prod aks-smarthire-prod
     ./infrastructure/scripts/azure-cost-control.sh start rg-smarthire-prod aks-smarthire-prod
     ```
   - **Wipe everything cleanly when finished:**
     ```bash
     ./infrastructure/scripts/azure-cost-control.sh destroy rg-smarthire-prod
     ```

---

## 3. Git Branching & Multi-Stage Pipeline Flow

The repository uses a standard 4-tier environment branching strategy:

| Git Branch | Target Namespace | Subdomain (`finbudi.com`) | Helm Values | Pipeline Gate |
|---|---|---|---|---|
| `develop` | `smarthire-dev` | `https://dev.smarthire.finbudi.com` | [values-dev.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/values-dev.yaml) | Auto-deploy on push |
| `qa` | `smarthire-qa` | `https://qa.smarthire.finbudi.com` | [values-qa.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/values-qa.yaml) | Auto-deploy + API smoke test |
| `preprod` | `smarthire-preprod` | `https://preprod.smarthire.finbudi.com` | [values-preprod.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/values-preprod.yaml) | Environment Approval Gate (UAT) |
| `main` | `smarthire-prod` | `https://smarthire.finbudi.com` | [values-prod.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/values-prod.yaml) | Manual Prod Release Approval |

### How API Calls & Domain Routing Work (`smarthire.finbudi.com`)
- [environment.prod.ts](file:///Users/vishnureddy/Documents/Ai/smarthire/frontend/src/environments/environment.prod.ts) sets `apiUrl: '/api'` (relative path).
- [ingress.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/templates/ingress.yaml) terminates HTTPS via `cert-manager` (`letsencrypt-prod`) and routes:
  - `https://smarthire.finbudi.com/` -> `frontend:80` (Angular 17 SPA)
  - `https://smarthire.finbudi.com/api/**` -> `api-gateway:8080` -> 7 backend microservices
- Because both UI and API share the exact same origin (`https://smarthire.finbudi.com`), browser cookies/auth/JWT calls hit zero cross-origin friction while `CORS_ALLOWED_ORIGINS` strictly restricts allowed origins per environment.

---

## 4. Step-by-Step Deployment Playbook

### Step 1: Install Prerequisites & Log in to Azure
Install locally: `az` (Azure CLI), `terraform`, `kubectl`, `helm`.
```bash
az login
az account show   # verify your Azure Free Trial subscription is selected
```

### Step 2: Provision Azure Cloud Infrastructure via Terraform
```bash
cd /Users/vishnureddy/Documents/Ai/smarthire/infrastructure/terraform-azure
cp terraform.tfvars.example terraform.tfvars
# Edit terraform.tfvars -> set budget_alert_email = "your-email@..."

terraform init
terraform plan -out=tfplan
terraform apply tfplan
```
Save the outputs (`resource_group_name`, `aks_cluster_name`, `acr_name`, `acr_login_server`, `key_vault_name`, `aks_kv_csi_client_id`, `tenant_id`).

### Step 3: Seed Key Vault Secrets & Install NGINX Ingress + cert-manager
```bash
cd /Users/vishnureddy/Documents/Ai/smarthire
./infrastructure/scripts/azure-setup-secrets-and-ingress.sh \
  <resource_group_name> <aks_cluster_name> <key_vault_name>
```
Note the **Public LoadBalancer IP** printed at the end!

### Step 4: Configure Namecheap DNS for `finbudi.com`
In **Namecheap Dashboard -> Domain List -> finbudi.com -> Manage -> Advanced DNS**, add:
- Type: `A Record` | Host: `smarthire` | Value: `<PUBLIC_LOADBALANCER_IP>` | TTL: `Automatic`
- Type: `A Record` | Host: `dev.smarthire` | Value: `<PUBLIC_LOADBALANCER_IP>` | TTL: `Automatic`
- Type: `A Record` | Host: `qa.smarthire` | Value: `<PUBLIC_LOADBALANCER_IP>` | TTL: `Automatic`
- Type: `A Record` | Host: `preprod.smarthire` | Value: `<PUBLIC_LOADBALANCER_IP>` | TTL: `Automatic`

Wait 2–5 minutes and confirm propagation:
```bash
nslookup smarthire.finbudi.com
```

### Step 5: Bootstrap In-Cluster Stateful Dependencies (Free-Credit Learning Mode)
First, deploy the lightweight Postgres/Redis/Kafka/RabbitMQ/Elasticsearch pod stack into your target namespace (e.g., `smarthire-dev` or `smarthire-prod`) once Key Vault CSI syncs `smarthire-secrets` during Step 6, **or** create the Postgres DBs via [db-init-job.yaml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/kubernetes/helm/smarthire/templates/db-init-job.yaml) (`--set dependencies.postgresInit.enabled=true`):
```bash
kubectl create namespace smarthire-dev
# Deploy infra dependencies after initial Helm release (or pre-seed smarthire-secrets for infra first)
kubectl apply -n smarthire-dev -f infrastructure/kubernetes/infra-dependencies.yaml
```
*(In enterprise production, replace `infra-dependencies.yaml` with `enable_managed_postgres = true` in Terraform + Azure Cache for Redis + Event Hubs/Confluent Cloud.)*

### Step 6: Wire Azure DevOps Multi-Stage Pipeline (`azure-pipelines.yml`)
1. Push your Git branches (`develop`, `qa`, `preprod`, `main`) to Azure Repos or GitHub:
   ```bash
   git push -u origin main develop qa preprod
   ```
2. In **Azure DevOps**:
   - **Project Settings -> Service connections -> New service connection -> Azure Resource Manager** (Workload Identity Federation or Service Principal scoped to `rg-smarthire-prod`), name it e.g. `azure-smarthire-sc`. Grant it `AcrPush` on ACR and `Azure Kubernetes Service Cluster User Role` on AKS.
   - **Pipelines -> Library -> + Variable group** named `smarthire-azure-vars` containing:
     - `AZURE_SERVICE_CONNECTION` = `azure-smarthire-sc`
     - `AZURE_RESOURCE_GROUP` = `<resource_group_name>`
     - `AKS_CLUSTER_NAME` = `<aks_cluster_name>`
     - `ACR_NAME` = `<acr_name>`
     - `ACR_LOGIN_SERVER` = `<acr_login_server>`
     - `KEY_VAULT_NAME` = `<key_vault_name>`
     - `TENANT_ID` = `<tenant_id>`
     - `AKS_KV_CLIENT_ID` = `<aks_kv_csi_client_id>`
   - **Pipelines -> Environments**: Create `smarthire-dev`, `smarthire-qa`, `smarthire-preprod`, and `smarthire-prod`. Under **Approvals and checks** on `smarthire-preprod` and `smarthire-prod`, add yourself as an approver!
   - **Pipelines -> New pipeline** -> either register [azure-pipelines.yml](file:///Users/vishnureddy/Documents/Ai/smarthire/azure-pipelines.yml) (smart path-detection dispatcher) **or** register each microservice's independent pipeline (`<service>/azure-pipeline.yml`) plus [azure-pipeline-platform.yml](file:///Users/vishnureddy/Documents/Ai/smarthire/infrastructure/azure-pipeline-platform.yml) so changing `job-service/` builds and rolls out **only** `job-service` via its own Helm release.
3. Test the full flow: merge feature code -> `develop` (auto-deploys Dev) -> PR to `qa` (auto-deploys QA) -> PR to `preprod` (waits for UAT approval) -> PR to `main` (waits for Prod approval -> live on **`https://smarthire.finbudi.com`**!).
4. Roll back an individual broken service without affecting any other service:
   ```bash
   helm rollback job-service 1 -n smarthire-prod
   ```

*(Prefer GitHub Actions instead? Set the same `AZURE_CREDENTIALS` secret and repository variables in GitHub and use [azure-cd.yml](file:///Users/vishnureddy/Documents/Ai/smarthire/.github/workflows/azure-cd.yml), which also auto-detects changed services or lets you pick a single service manually via **Run workflow**.)*

---

## 5. Who Owns What in a Real Company? (Dev vs DevOps vs Cloud/Security)

Almost **everything outside Java/Angular application logic** in SmartHire is enterprise DevOps & Cloud Engineering work. In a real company, work is split across three teams:

| Work Built in SmartHire | Application Team (Backend / Frontend Devs) | DevOps / Platform / SRE Team | Cloud Infrastructure / Security Team |
|---|---|---|---|
| 8 Spring Boot microservices, REST APIs, Saga/Outbox, Angular SPA, Flyway SQL, JUnit/JaCoCo tests | **Primary Owner** | Enforces 80% gate in CI | Reviews auth/crypto/input posture |
| Multi-stage Dockerfiles (`frontend`, 8 Java apps), `.dockerignore`, unprivileged Nginx (`8080`) | Maintains `pom.xml` / `package.json` | **Primary Owner** | Base image CVE scanning policy |
| Helm chart (`deployments.yaml`, `hpa.yaml`, `pdb.yaml`, `values-*.yaml`, probes) & Ingress TLS | Supplies app ports/health paths | **Primary Owner** | Ingress WAF / TLS cipher policies |
| `azure-pipelines.yml` & `.github/workflows/azure-cd.yml` (Dev/QA/PreProd/Prod + approvals) | Triggers PRs & fixes failing tests | **Primary Owner** | Approves service connection permissions |
| Kubernetes `NetworkPolicy`, Secrets Store CSI `SecretProviderClass` | Reads env vars only | **Co-Owner** (manifests) | **Co-Owner** (RBAC & Vault policies) |
| Terraform (`network.tf`, `main.tf`): Hub/Spoke VNets, Subnets, Peering, NSG Firewalls, AKS, ACR, Key Vault | Does not touch cloud networking | Collaborates on AKS sizing/outputs | **Primary Owner** |
| DNS (`finbudi.com`), FinOps Budget Alerts (`$150` cap), Stop/Start/Destroy automation | Does not manage DNS/billing | **Co-Owner** (automation scripts) | **Primary Owner** (Cost & DNS governance) |
