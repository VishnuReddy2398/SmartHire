# =============================================================================
# providers.tf — Terraform Version Pins, Azure Provider Auth & Resource Group
# =============================================================================
# HOW TERRAFORM READS THESE FILES:
# Terraform automatically loads EVERY *.tf file in this folder together as one
# unit (file names are for human organization; order does not matter).
# Variable values are picked in this priority order (highest wins):
#   1. -var="..." CLI flags
#   2. terraform.tfvars (your local gitignored file!)
#   3. Environment variables named TF_VAR_<variable_name>
#   4. "default = ..." inside variables.tf
# =============================================================================

terraform {
  # Minimum Terraform binary version required on your Mac or CI runner
  required_version = ">= 1.5.0"

  # Plugins Terraform downloads during `terraform init` into local `.terraform/`
  required_providers {
    # Official Microsoft Azure Resource Manager provider (creates VNets, AKS, ACR, Key Vault)
    azurerm = {
      source  = "hashicorp/azurerm"
      version = "~> 3.105" # Allows safe 3.x minor upgrades (>=3.105.0, <4.0.0)
    }
    # Official HashiCorp Random provider (creates unique 6-char suffix for global Azure names)
    random = {
      source  = "hashicorp/random"
      version = "~> 3.6"
    }
  }
}

provider "azurerm" {
  # Provider-wide safety & cleanup rules
  features {
    key_vault {
      # When true, `terraform destroy` permanently wipes deleted Key Vaults immediately instead
      # of holding them for 7-day soft-delete (which would block recreating the same vault name).
      # Value picks `var.key_vault_purge_protection` (false in terraform.tfvars -> `!false = true`).
      purge_soft_delete_on_destroy    = !var.key_vault_purge_protection
      # Automatically recovers a soft-deleted Key Vault if recreated with the same name
      recover_soft_deleted_key_vaults = true
    }
    resource_group {
      # Allows `terraform destroy` to clean up the Resource Group cleanly even if AKS/Ingress
      # attached extra sub-resources during testing
      prevent_deletion_if_contains_resources = false
    }
  }
}

# "data" block does NOT create anything — it reads your current `az login` session!
# Gives Terraform:
#   - tenant_id       : Microsoft Entra ID directory UUID
#   - subscription_id : Azure subscription UUID
#   - object_id       : Your signed-in Azure user's Object ID (used in main.tf for Key Vault RBAC)
data "azurerm_client_config" "current" {}

# Local computed constants reused across network.tf and main.tf to avoid repetition
locals {
  # Combines project + var.environment (picked from terraform.tfvars -> "prod") => "smarthire-prod"
  prefix = "smarthire-${var.environment}"

  # Metadata tags attached to Azure resources so Cost Management can group bills by Project/Env
  tags = {
    Project     = "SmartHire-AI"
    Environment = var.environment
    Domain      = "smarthire.finbudi.com"
    ManagedBy   = "Terraform"
  }
}

# Level-3 Azure Folder ("Resource Group"): holds ALL SmartHire cloud objects together.
# Deleting this single Resource Group deletes everything inside it cleanly.
resource "azurerm_resource_group" "rg" {
  name     = "rg-${local.prefix}" # Evaluates to "rg-smarthire-prod"
  location = var.location         # Picked from terraform.tfvars ("eastus") instead of default ("centralindia")
  tags     = local.tags           # Applies the standard FinOps/ownership tags defined above
}
