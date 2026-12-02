variable "environment" {
  type        = string
  default     = "prod"
  description = "Deployment environment name (dev, qa, preprod, prod)"
}

variable "location" {
  type        = string
  default     = "centralindia"
  description = "Azure region (pick a region where trial VM SKUs such as Standard_B2ms/D2s_v3 have quota)"
}

variable "aks_vm_size" {
  type        = string
  default     = "Standard_B2ms"
  description = "Cost-effective VM SKU for Azure $200 free-credit learning (2 vCPU, 8 GiB RAM)"
}

variable "aks_min_nodes" {
  type        = number
  default     = 1
  description = "Minimum AKS worker count (keep 1 during learning to conserve $200 credit)"
}

variable "aks_max_nodes" {
  type        = number
  default     = 2
  description = "Maximum AKS worker count under autoscaling"
}

variable "enable_azure_firewall" {
  type        = bool
  default     = false
  description = "Keep false on $200 free credit (~$900/mo); set true in enterprise production hub VNet"
}

variable "enable_managed_postgres" {
  type        = bool
  default     = false
  description = "Set true to provision Azure Database for PostgreSQL Flexible Server (B1ms); false uses in-cluster Postgres for $200 credit savings"
}

variable "postgres_admin_password" {
  type        = string
  sensitive   = true
  default     = ""
  description = "Master password when enable_managed_postgres=true (inject via TF_VAR_postgres_admin_password)"
}

variable "key_vault_purge_protection" {
  type        = bool
  default     = false
  description = "Set true in real enterprise prod; false in $200 free-credit learning so teardown deletes cleanly"
}

variable "budget_amount_usd" {
  type        = number
  default     = 150
  description = "Monthly budget alert ceiling inside your $200 Azure free credit"
}

variable "budget_alert_email" {
  type        = string
  description = "Email address to alert at 50%, 80%, and 100% of budget_amount_usd"
}
