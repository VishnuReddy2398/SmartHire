#!/usr/bin/env bash
# =============================================================================
# FinOps Cost-Protection Script for Azure $200 Free Credit
# Usage:
#   ./azure-cost-control.sh stop    <RESOURCE_GROUP> <AKS_NAME>   # Pause AKS VM billing ($0 compute)
#   ./azure-cost-control.sh start   <RESOURCE_GROUP> <AKS_NAME>   # Resume AKS cluster cleanly
#   ./azure-cost-control.sh destroy <RESOURCE_GROUP>              # Delete EVERY Azure resource
# =============================================================================
set -euo pipefail

ACTION="${1:?Usage: $0 <stop|start|destroy> <RESOURCE_GROUP> [AKS_NAME]}"
RG="${2:?Missing RESOURCE_GROUP}"
AKS="${3:-}"

case "$ACTION" in
  stop)
    : "${AKS:?Pass AKS_NAME for stop}"
    echo "Stopping AKS cluster $AKS in $RG (preserves config, stops VM compute charges)..."
    az aks stop --resource-group "$RG" --name "$AKS"
    ;;
  start)
    : "${AKS:?Pass AKS_NAME for start}"
    echo "Starting AKS cluster $AKS in $RG..."
    az aks start --resource-group "$RG" --name "$AKS"
    ;;
  destroy)
    echo "Deleting ENTIRE Resource Group $RG cleanly (stops all Azure billing)..."
    az group delete --name "$RG" --yes --no-wait
    echo "Delete requested cleanly for $RG."
    ;;
  *)
    echo "Unknown action: $ACTION (expected: stop | start | destroy)" >&2
    exit 1
    ;;
esac
