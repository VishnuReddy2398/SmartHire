# =============================================================================
# variables.tf — Input Parameters ("Knobs") for Your Azure Infrastructure
# =============================================================================
# WHERE VALUES ARE PICKED FROM (Highest Priority Wins):
#   1. CLI flag         : terraform plan -var="location=eastus"
#   2. tfvars file      : infrastructure/terraform-azure/terraform.tfvars (gitignored!)
#   3. Shell env var    : export TF_VAR_postgres_admin_password="..."
#   4. Fallback default : The `default = ...` line in this file (used if 1–3 omit it)
#
# Right now your local `terraform.tfvars` overrides `location`, `aks_vm_size`,
# `aks_max_nodes`, and supplies required `budget_alert_email`.
# =============================================================================

variable "environment" {
  type        = string
  default     = "prod" # Overridden if terraform.tfvars sets `environment = "dev"`, etc.
  description = "Deployment environment name (dev, qa, preprod, prod)"
}

variable "location" {
  type        = string
  default     = "centralindia" # Fallback only; your local terraform.tfvars sets this to "eastus" (Free Trial quota verified)
  description = "Azure region (pick a region where trial VM SKUs such as Standard_D2s_v4 have quota)"
}

variable "aks_vm_size" {
  type        = string
  default     = "Standard_B2ms" # Fallback only; your local terraform.tfvars sets "Standard_D2s_v4" (2 vCPU, 8 GiB RAM, unrestricted in eastus)
  description = "Cost-effective VM SKU for Azure $200 free-credit learning (2 vCPU, 8 GiB RAM)"
}

variable "aks_min_nodes" {
  type        = number
  default     = 1 # Minimum VM count = 1 node (1 x 2 vCPUs = 2 vCPUs, ~$70/mo when running continuously)
  description = "Minimum AKS worker count (keep 1 during learning to conserve $200 credit)"
}

variable "aks_max_nodes" {
  type        = number
  default     = 3 # Overridden to 2 in terraform.tfvars so autoscaler never exceeds Free Trial 4-vCPU cap (2 x 2 = 4 vCPUs)
  description = "Maximum AKS worker count under autoscaling (keeps headroom for prod pods within $200 credit)"
}

variable "enable_azure_firewall" {
  type        = bool
  default     = false # Feature flag (`false` skips expensive ~$900/mo Azure Firewall in main.tf via `count = 0`)
  description = "Keep false on $200 free credit (~$900/mo); set true in enterprise production hub VNet"
}

variable "enable_managed_postgres" {
  type        = bool
  default     = false # Feature flag (`false` uses in-cluster Postgres inside AKS; `true` provisions managed Azure Postgres)
  description = "Set true to provision Azure Database for PostgreSQL Flexible Server (B1ms); false uses in-cluster Postgres for $200 credit savings"
}

variable "postgres_admin_password" {
  type        = string
  sensitive   = true # Tells Terraform NEVER to print this value in terminal logs (`(sensitive value)`)
  default     = ""   # Unused while `enable_managed_postgres = false`; if true, inject via `export TF_VAR_postgres_admin_password=...`
  description = "Master password when enable_managed_postgres=true (inject via TF_VAR_postgres_admin_password)"
}

variable "key_vault_purge_protection" {
  type        = bool
  default     = false # In enterprise prod set `true` (prevents permanent vault deletion for 7–90 days); `false` allows clean learning teardown
  description = "Set true in real enterprise prod; false in $200 free-credit learning so teardown deletes cleanly"
}

variable "enable_budget" {
  type        = bool
  default     = true # Creates the $150 monthly budget email alert in main.tf
  description = "Enable Azure Consumption Budget alert (set false if Free Trial subscription restricts RG budgets)"
}

variable "budget_start_date" {
  type        = string
  default     = "2026-12-01T00:00:00Z" # Azure Budgets API requires the 1st day of the current UTC month
  description = "First day of the current month in UTC (YYYY-MM-01T00:00:00Z) required by Azure Budgets"
}

variable "budget_amount_usd" {
  type        = number
  default     = 150 # Triggers alerts at 50% ($75), 80% ($120), and 100% ($150) — well below your $200 free credit
  description = "Monthly budget alert ceiling inside your $200 Azure free credit"
}

variable "budget_alert_email" {
  type        = string
  # Notice NO `default = ...` here! Because it has no default, Terraform REQUIRES this in terraform.tfvars (or -var)
  description = "Email address to alert at 50%, 80%, and 100% of budget_amount_usd"
}
