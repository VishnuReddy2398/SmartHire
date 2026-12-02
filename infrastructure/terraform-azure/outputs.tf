# =============================================================================
# outputs.tf — Printed Infrastructure Values After `terraform apply`
# =============================================================================
# WHAT OUTPUTS ARE & WHERE YOU USE THEM:
# Because names like ACR and Key Vault include a 6-character random suffix, you
# don't know their exact final names until Azure creates them. `outputs.tf`
# prints those generated IDs/names to your terminal cleanly (and lets you query
# them anytime later via `terraform output`!).
#
# HOW EACH OUTPUT CONNECTS TO YOUR GITHUB ACTIONS & SETUP SCRIPTS:
#   - Resource Group / AKS / Key Vault  -> passed to `azure-setup-secrets-and-ingress.sh`
#   - 7 GitHub Variables (Actions UI)   -> read by `.github/workflows/azure-cd.yml`
#   None of these outputs are passwords — they are non-secret names & UUIDs!
# =============================================================================

# Value: "rg-smarthire-prod"
# Used in: GitHub Repo Variable `AZURE_RESOURCE_GROUP` + arg #1 of `azure-setup-secrets-and-ingress.sh` + `az aks get-credentials -g ...`
output "resource_group_name" {
  value = azurerm_resource_group.rg.name
}

# Value: "acrsmarthire<random6>" (example: "acrsmarthirek9x4m2")
# Used in: GitHub Repo Variable `ACR_NAME` -> `.github/workflows/azure-cd.yml` runs `az acr login --name ...`
output "acr_name" {
  value = azurerm_container_registry.acr.name
}

# Value: "acrsmarthire<random6>.azurecr.io"
# Used in: GitHub Repo Variable `ACR_LOGIN_SERVER` -> tags & pushes images to `<server>/smarthire/<svc>:<sha>`
output "acr_login_server" {
  value = azurerm_container_registry.acr.login_server
}

# Value: "kv-smarthire-<random6>" (example: "kv-smarthire-k9x4m2")
# Used in: GitHub Repo Variable `KEY_VAULT_NAME` + arg #3 of `azure-setup-secrets-and-ingress.sh`
output "key_vault_name" {
  value = azurerm_key_vault.kv.name
}

# Value: "aks-smarthire-prod"
# Used in: GitHub Repo Variable `AKS_CLUSTER_NAME` + arg #2 of `azure-setup-secrets-and-ingress.sh` + `az aks start/stop`
output "aks_cluster_name" {
  value = azurerm_kubernetes_cluster.aks.name
}

# Value: UUID of AKS's Key Vault CSI Managed Identity (created automatically inside Azure)
# Used in: GitHub Repo Variable `AKS_KV_CLIENT_ID` -> `azure-secretproviderclass.yaml` uses it to authenticate AKS pods -> Key Vault
output "aks_kv_csi_client_id" {
  value = azurerm_kubernetes_cluster.aks.key_vault_secrets_provider[0].secret_identity[0].client_id
}

# Value: UUID of your Microsoft Entra ID directory ("709194ac-38ce-4202-ad9f-80f86693c029")
# Used in: GitHub Repo Variable `AZURE_TENANT_ID` -> tells Key Vault CSI which Entra directory owns the vault
output "tenant_id" {
  value = data.azurerm_client_config.current.tenant_id
}

# Value: Full Azure Resource ID of Hub VNet (`vnet-hub-prod`)
# Used for: Reference / later Hub peering or diagnostics (`az network vnet peering list`)
output "hub_vnet_id" {
  value = azurerm_virtual_network.hub.id
}

# Value: Full Azure Resource ID of Spoke VNet (`vnet-smarthire-prod`)
# Used for: Reference / adding extra subnets or inspecting connected AKS NICs
output "spoke_vnet_id" {
  value = azurerm_virtual_network.spoke.id
}

# Value: "postgres-service (in-cluster)" while `enable_managed_postgres = false`
# (If flipped `true`, prints Managed Azure PostgreSQL hostname `<server>.postgres.database.azure.com`)
output "postgres_fqdn" {
  value = var.enable_managed_postgres ? azurerm_postgresql_flexible_server.postgres[0].fqdn : "postgres-service (in-cluster)"
}
