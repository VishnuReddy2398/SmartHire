# =============================================================================
# main.tf — Core SmartHire Cloud Infrastructure (ACR, Key Vault, AKS, IAM, Budget)
# =============================================================================
# WHAT THIS FILE PROVISIONALLY CREATES WHEN YOU RUN `terraform apply`:
#   1. Unique 6-character random suffix (ACR & Key Vault names must be globally unique!)
#   2. Azure Container Registry (ACR) — private Docker image repository
#   3. Azure Key Vault — RBAC secrets store (`GEMINI-API-KEY`, `POSTGRES-PASSWORD`, etc.)
#   4. Azure Kubernetes Service (AKS) — Free control plane + 1..2 autoscaling worker VMs
#   5. Zero-password Managed Identity RBAC (`AcrPull`, `Key Vault Secrets User`)
#   6. Optional Managed PostgreSQL (`enable_managed_postgres = false` right now)
#   7. Optional Hub Azure Firewall (`enable_azure_firewall = false` right now)
#   8. Monthly Cost Budget Alert ($150 ceiling -> alerts at 50%, 80%, 100%)
# =============================================================================

# Generates a deterministic 6-char lowercase alphanumeric suffix (stored in terraform.tfstate)
# Example result: "k9x4m2" => ACR: "acrsmarthirek9x4m2", Key Vault: "kv-smarthire-k9x4m2"
resource "random_string" "suffix" {
  length  = 6
  upper   = false
  special = false
}

# -----------------------------------------------------------------------------
# 1. AZURE CONTAINER REGISTRY (ACR — Private Docker Hub for SmartHire Images)
# -----------------------------------------------------------------------------
resource "azurerm_container_registry" "acr" {
  name                = "acrsmarthire${random_string.suffix.result}" # Must be globally unique alphanumeric only!
  resource_group_name = azurerm_resource_group.rg.name
  location            = azurerm_resource_group.rg.location
  # Picks "Standard" (100 GiB storage) when var.environment == "prod", else "Basic" (10 GiB)
  sku                 = var.environment == "prod" ? "Standard" : "Basic"
  admin_enabled       = false # Security best practice: NO static admin username/password! Uses Entra RBAC instead.
  tags                = local.tags
}

# -----------------------------------------------------------------------------
# 2. AZURE KEY VAULT (RBAC-Protected Encrypted Secrets Store)
# -----------------------------------------------------------------------------
resource "azurerm_key_vault" "kv" {
  name                       = "kv-smarthire-${random_string.suffix.result}" # Globally unique DNS name (`*.vault.azure.net`)
  location                   = azurerm_resource_group.rg.location
  resource_group_name        = azurerm_resource_group.rg.name
  tenant_id                  = data.azurerm_client_config.current.tenant_id    # Binds vault to your Microsoft Entra directory
  sku_name                   = "standard"                                      # Standard software-protected keys (cheaper than Premium HSM)
  enable_rbac_authorization  = true                                            # Modern Azure RBAC control (no legacy Vault Access Policies!)
  soft_delete_retention_days = 7                                               # Minimum 7 days safety retention
  purge_protection_enabled   = var.key_vault_purge_protection                  # `false` for Free Trial so `terraform destroy` works cleanly
  tags                       = local.tags
}

# IAM Rule #1: Grants YOUR logged-in Azure user permission to upload secrets (GEMINI-API-KEY, POSTGRES-PASSWORD, etc.)
# Even subscription Owners do not get Key Vault Data-Plane secret access automatically when RBAC is enabled!
resource "azurerm_role_assignment" "kv_admin_current_user" {
  scope                = azurerm_key_vault.kv.id                   # Narrow scope: ONLY this Key Vault!
  role_definition_name = "Key Vault Secrets Officer"               # Can create/update/read secrets
  principal_id         = data.azurerm_client_config.current.object_id # Your signed-in Azure user Object ID
}

# -----------------------------------------------------------------------------
# 3. AZURE KUBERNETES SERVICE (AKS — Managed Kubernetes Cluster)
# -----------------------------------------------------------------------------
resource "azurerm_kubernetes_cluster" "aks" {
  name                      = "aks-${local.prefix}"                   # "aks-smarthire-prod"
  location                  = azurerm_resource_group.rg.location
  resource_group_name       = azurerm_resource_group.rg.name
  dns_prefix                = "aks-${local.prefix}"                   # Control plane API hostname prefix
  sku_tier                  = "Free"                                  # $0/hr control plane! Saves ~$73/mo vs Standard SLA tier
  oidc_issuer_enabled       = true                                    # Enables Kubernetes pods to prove identity via OIDC tokens
  workload_identity_enabled = true                                    # Enables zero-secret Azure Workload Identity for pods
  tags                      = local.tags

  # Worker VM nodes pool running inside Spoke subnet `snet-aks-nodes` (10.20.0.0/20)
  default_node_pool {
    name                = "system"
    vm_size             = var.aks_vm_size                        # From terraform.tfvars: "Standard_D2s_v4" (2 vCPU, 8 GiB RAM)
    vnet_subnet_id      = azurerm_subnet.aks_nodes.id            # Plugs worker VMs directly into 10.20.0.0/20
    enable_auto_scaling = true                                   # Automatically scales up/down based on pod CPU/RAM requests
    min_count           = var.aks_min_nodes                      # From terraform.tfvars: 1 node (2 vCPUs)
    max_count           = var.aks_max_nodes                      # From terraform.tfvars: 2 nodes max (4 vCPUs = Free Trial limit!)
    os_disk_size_gb     = 32                                     # Minimal OS disk size to save disk charges
  }

  # Gives the AKS cluster itself an Azure-managed identity (zero passwords!)
  identity {
    type = "SystemAssigned"
  }

  # Kubernetes cluster internal pod/service networking
  network_profile {
    network_plugin      = "azure"
    network_plugin_mode = "overlay"                              # Azure CNI Overlay: pods get virtual overlay IPs without exhausting subnet IPs!
    network_policy      = "azure"                                # Enforces Kubernetes NetworkPolicy firewalls between pods/namespaces
    service_cidr        = "10.240.0.0/16"                        # Virtual ClusterIP range for Kubernetes Services (MUST NOT overlap 10.10 or 10.20!)
    dns_service_ip      = "10.240.0.10"                          # CoreDNS cluster IP inside service_cidr
  }

  # Enables the Secrets Store CSI Driver add-on so pods mount Azure Key Vault secrets into `smarthire-secrets`
  key_vault_secrets_provider {
    secret_rotation_enabled = true                               # Refreshes Kubernetes Secret automatically if you rotate a key in Key Vault!
  }
}

# IAM Rule #2: Gives AKS worker nodes (`kubelet_identity`) read-only permission to pull private Docker images from ACR
# Note: Kubernetes uses `kubelet_identity`, NOT the control plane identity!
resource "azurerm_role_assignment" "aks_acr_pull" {
  principal_id                     = azurerm_kubernetes_cluster.aks.kubelet_identity[0].object_id
  role_definition_name             = "AcrPull"                   # Pull images ONLY (cannot delete or overwrite images)
  scope                            = azurerm_container_registry.acr.id
  skip_service_principal_aad_check = true                        # Speeds up assignment for newly created identities
}

# IAM Rule #3: Gives AKS Key Vault CSI add-on read-only secret permission on `kv-smarthire-<suffix>`
resource "azurerm_role_assignment" "aks_kv_secrets_user" {
  principal_id                     = azurerm_kubernetes_cluster.aks.key_vault_secrets_provider[0].secret_identity[0].object_id
  role_definition_name             = "Key Vault Secrets User"      # Read secret values ONLY (cannot edit or delete Key Vault)
  scope                            = azurerm_key_vault.kv.id
  skip_service_principal_aad_check = true
}

# -----------------------------------------------------------------------------
# 4. OPTIONAL MANAGED POSTGRESQL FLEXIBLE SERVER (OFF by default: count = 0)
# -----------------------------------------------------------------------------
# Kept `enable_managed_postgres = false` so in-cluster Postgres runs on AKS ($0 extra VM).
# Flip `enable_managed_postgres = true` + set `TF_VAR_postgres_admin_password` anytime for Managed PaaS DB.
resource "azurerm_private_dns_zone" "postgres" {
  count               = var.enable_managed_postgres ? 1 : 0      # `count = 0` means Terraform skips creating this completely
  name                = "${local.prefix}.postgres.database.azure.com"
  resource_group_name = azurerm_resource_group.rg.name
}

resource "azurerm_private_dns_zone_virtual_network_link" "postgres" {
  count                 = var.enable_managed_postgres ? 1 : 0
  name                  = "pdns-link-${local.prefix}"
  private_dns_zone_name = azurerm_private_dns_zone.postgres[0].name
  virtual_network_id    = azurerm_virtual_network.spoke.id
  resource_group_name   = azurerm_resource_group.rg.name
}

resource "azurerm_postgresql_flexible_server" "postgres" {
  count                         = var.enable_managed_postgres ? 1 : 0
  name                          = "pg-${local.prefix}-${random_string.suffix.result}"
  resource_group_name           = azurerm_resource_group.rg.name
  location                      = azurerm_resource_group.rg.location
  version                       = "16"
  delegated_subnet_id           = azurerm_subnet.data.id         # Injects directly into private `snet-data` (10.20.20.0/24)
  private_dns_zone_id           = azurerm_private_dns_zone.postgres[0].id
  public_network_access_enabled = false                          # Zero public internet DB exposure!
  administrator_login           = "smarthire"
  administrator_password        = var.postgres_admin_password
  sku_name                      = "B_Standard_B1ms"
  storage_mb                    = 32768
  backup_retention_days         = 7
  zone                          = "1"
  tags                          = local.tags

  depends_on = [azurerm_private_dns_zone_virtual_network_link.postgres]
}

# -----------------------------------------------------------------------------
# 5. OPTIONAL HUB AZURE FIREWALL (OFF by default: count = 0, saves ~$900/mo!)
# -----------------------------------------------------------------------------
resource "azurerm_public_ip" "fw_pip" {
  count               = var.enable_azure_firewall ? 1 : 0
  name                = "pip-azfw-${local.prefix}"
  location            = azurerm_resource_group.rg.location
  resource_group_name = azurerm_resource_group.rg.name
  allocation_method   = "Static"
  sku                 = "Standard"
}

resource "azurerm_firewall" "hub_fw" {
  count               = var.enable_azure_firewall ? 1 : 0
  name                = "afw-hub-${local.prefix}"
  location            = azurerm_resource_group.rg.location
  resource_group_name = azurerm_resource_group.rg.name
  sku_name            = "AZFW_VNet"
  sku_tier            = "Basic"

  ip_configuration {
    name                 = "configuration"
    subnet_id            = azurerm_subnet.hub_firewall.id          # Uses "AzureFirewallSubnet" in Hub VNet (10.10.1.0/24)
    public_ip_address_id = azurerm_public_ip.fw_pip[0].id
  }
}

# -----------------------------------------------------------------------------
# 6. FINOPS COST GUARDRAIL — $150 Monthly Budget Email Alert
# -----------------------------------------------------------------------------
resource "azurerm_consumption_budget_resource_group" "budget" {
  count             = var.enable_budget ? 1 : 0
  name              = "budget-${local.prefix}"
  resource_group_id = azurerm_resource_group.rg.id               # Tracks spending across all SmartHire resources
  amount            = var.budget_amount_usd                      # From variables.tf: $150 USD
  time_grain        = "Monthly"

  time_period {
    start_date = var.budget_start_date                           # Must be 1st of current UTC month ("2026-12-01T00:00:00Z")
  }

  lifecycle {
    # Prevents Terraform from trying to modify start_date next month if re-run
    ignore_changes = [time_period]
  }

  # Alert 1: Email when spending hits 50% ($75 of $150)
  notification {
    enabled        = true
    threshold      = 50
    operator       = "GreaterThan"
    contact_emails = [var.budget_alert_email]
  }

  # Alert 2: Warning email at 80% ($120 of $150)
  notification {
    enabled        = true
    threshold      = 80
    operator       = "GreaterThan"
    contact_emails = [var.budget_alert_email]
  }

  # Alert 3: Urgent email at 100% ($150 of $150)
  notification {
    enabled        = true
    threshold      = 100
    operator       = "GreaterThan"
    contact_emails = [var.budget_alert_email]
  }
}
