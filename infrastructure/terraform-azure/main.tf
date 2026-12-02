# =============================================================================
# Azure Container Registry (ACR), Azure Key Vault, AKS (Azure Kubernetes),
# Optional Managed PostgreSQL, Optional Hub Azure Firewall, and FinOps Budget
# =============================================================================

resource "random_string" "suffix" {
  length  = 6
  upper   = false
  special = false
}

# 1. Azure Container Registry (ACR — Azure equivalent of AWS ECR)
resource "azurerm_container_registry" "acr" {
  name                = "acrsmarthire${random_string.suffix.result}"
  resource_group_name = azurerm_resource_group.rg.name
  location            = azurerm_resource_group.rg.location
  sku                 = var.environment == "prod" ? "Standard" : "Basic"
  admin_enabled       = false
  tags                = local.tags
}

# 2. Azure Key Vault (RBAC-enabled Secrets Store)
resource "azurerm_key_vault" "kv" {
  name                        = "kv-smarthire-${random_string.suffix.result}"
  location                    = azurerm_resource_group.rg.location
  resource_group_name         = azurerm_resource_group.rg.name
  tenant_id                   = data.azurerm_client_config.current.tenant_id
  sku_name                    = "standard"
  enable_rbac_authorization   = true
  soft_delete_retention_days  = 7
  purge_protection_enabled    = var.key_vault_purge_protection
  tags                        = local.tags
}

# Grant the Terraform operator permission to manage initial secrets in Key Vault
resource "azurerm_role_assignment" "kv_admin_current_user" {
  scope                = azurerm_key_vault.kv.id
  role_definition_name = "Key Vault Secrets Officer"
  principal_id         = data.azurerm_client_config.current.object_id
}

# 3. Azure Kubernetes Service (AKS — Azure managed Kubernetes, equivalent of EKS)
resource "azurerm_kubernetes_cluster" "aks" {
  name                      = "aks-${local.prefix}"
  location                  = azurerm_resource_group.rg.location
  resource_group_name       = azurerm_resource_group.rg.name
  dns_prefix                = "aks-${local.prefix}"
  sku_tier                  = "Free" # Free control plane ($0/hr), preserves $200 credit
  oidc_issuer_enabled       = true
  workload_identity_enabled = true
  tags                      = local.tags

  default_node_pool {
    name                = "system"
    vm_size             = var.aks_vm_size
    vnet_subnet_id      = azurerm_subnet.aks_nodes.id
    enable_auto_scaling = true
    min_count           = var.aks_min_nodes
    max_count           = var.aks_max_nodes
    os_disk_size_gb     = 32
  }

  identity {
    type = "SystemAssigned"
  }

  # Azure CNI Overlay + Azure Network Policy enforces Kubernetes NetworkPolicies at pod level
  network_profile {
    network_plugin      = "azure"
    network_plugin_mode = "overlay"
    network_policy      = "azure"
    service_cidr        = "10.240.0.0/16"
    dns_service_ip      = "10.240.0.10"
  }

  key_vault_secrets_provider {
    secret_rotation_enabled = true
  }
}

# Allow AKS Kubelet Managed Identity to pull private images from ACR without static passwords
resource "azurerm_role_assignment" "aks_acr_pull" {
  principal_id                     = azurerm_kubernetes_cluster.aks.kubelet_identity[0].object_id
  role_definition_name             = "AcrPull"
  scope                            = azurerm_container_registry.acr.id
  skip_service_principal_aad_check = true
}

# Allow AKS Key Vault Secrets CSI Provider identity to read secrets from Key Vault
resource "azurerm_role_assignment" "aks_kv_secrets_user" {
  principal_id                     = azurerm_kubernetes_cluster.aks.key_vault_secrets_provider[0].secret_identity[0].object_id
  role_definition_name             = "Key Vault Secrets User"
  scope                            = azurerm_key_vault.kv.id
  skip_service_principal_aad_check = true
}

# 4. Optional Managed PostgreSQL Flexible Server inside private snet-data
resource "azurerm_private_dns_zone" "postgres" {
  count               = var.enable_managed_postgres ? 1 : 0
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
  delegated_subnet_id           = azurerm_subnet.data.id
  private_dns_zone_id           = azurerm_private_dns_zone.postgres[0].id
  public_network_access_enabled = false
  administrator_login           = "smarthire"
  administrator_password        = var.postgres_admin_password
  sku_name                      = "B_Standard_B1ms"
  storage_mb                    = 32768
  backup_retention_days         = 7
  zone                          = "1"
  tags                          = local.tags

  depends_on = [azurerm_private_dns_zone_virtual_network_link.postgres]
}

# 5. Optional Hub Azure Firewall (disabled by default to protect $200 free credit)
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
    subnet_id            = azurerm_subnet.hub_firewall.id
    public_ip_address_id = azurerm_public_ip.fw_pip[0].id
  }
}

# 6. Azure Cost Budget Alert inside Resource Group ($150 alert on $200 free credit)
resource "azurerm_consumption_budget_resource_group" "budget" {
  count             = var.enable_budget ? 1 : 0
  name              = "budget-${local.prefix}"
  resource_group_id = azurerm_resource_group.rg.id
  amount            = var.budget_amount_usd
  time_grain        = "Monthly"

  time_period {
    start_date = var.budget_start_date
  }

  lifecycle {
    ignore_changes = [time_period]
  }

  notification {
    enabled        = true
    threshold      = 50
    operator       = "GreaterThan"
    contact_emails = [var.budget_alert_email]
  }

  notification {
    enabled        = true
    threshold      = 80
    operator       = "GreaterThan"
    contact_emails = [var.budget_alert_email]
  }

  notification {
    enabled        = true
    threshold      = 100
    operator       = "GreaterThan"
    contact_emails = [var.budget_alert_email]
  }
}
