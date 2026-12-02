#!/usr/bin/env bash
# =============================================================================
# One-time setup after `terraform apply` in infrastructure/terraform-azure:
# 1) Connects kubectl to AKS
# 2) Seeds required secrets into Azure Key Vault (zero secrets committed in Git)
# 3) Installs ingress-nginx + cert-manager + Let's Encrypt ClusterIssuer
# 4) Prints the public LoadBalancer IP to configure in Namecheap DNS (finbudi.com)
# =============================================================================
set -euo pipefail

RG="${1:?Usage: $0 <RESOURCE_GROUP> <AKS_NAME> <KEY_VAULT_NAME>}"
AKS="${2:?Usage: $0 <RESOURCE_GROUP> <AKS_NAME> <KEY_VAULT_NAME>}"
KV="${3:?Usage: $0 <RESOURCE_GROUP> <AKS_NAME> <KEY_VAULT_NAME>}"

echo "==> Fetching AKS kubeconfig..."
az aks get-credentials --resource-group "$RG" --name "$AKS" --overwrite-existing

echo "==> Populating Azure Key Vault ($KV)..."
read -rsp "Enter POSTGRES_PASSWORD: " PG_PASS; echo
read -rsp "Enter REDIS_PASSWORD: " REDIS_PASS; echo
read -rsp "Enter RABBITMQ_PASSWORD: " RMQ_PASS; echo
read -rsp "Enter GEMINI_API_KEY (or leave blank if using OpenAI/OpenRouter): " GEMINI_KEY; echo
read -rsp "Enter MAIL_USERNAME (optional): " MAIL_USER; echo
read -rsp "Enter MAIL_PASSWORD (optional): " MAIL_PASS; echo
JWT_SEC="$(openssl rand -base64 48 | tr -d '\n')"

az keyvault secret set --vault-name "$KV" --name JWT-SECRET --value "$JWT_SEC" >/dev/null
az keyvault secret set --vault-name "$KV" --name POSTGRES-PASSWORD --value "$PG_PASS" >/dev/null
az keyvault secret set --vault-name "$KV" --name REDIS-PASSWORD --value "$REDIS_PASS" >/dev/null
az keyvault secret set --vault-name "$KV" --name RABBITMQ-PASSWORD --value "$RMQ_PASS" >/dev/null
az keyvault secret set --vault-name "$KV" --name GEMINI-API-KEY --value "${GEMINI_KEY:-CHANGE_ME}" >/dev/null
az keyvault secret set --vault-name "$KV" --name OPENAI-API-KEY --value "CHANGE_ME" >/dev/null
az keyvault secret set --vault-name "$KV" --name OPENROUTER-API-KEY --value "CHANGE_ME" >/dev/null
az keyvault secret set --vault-name "$KV" --name LOCAL-LLM-API-KEY --value "CHANGE_ME" >/dev/null
az keyvault secret set --vault-name "$KV" --name MAIL-USERNAME --value "${MAIL_USER:-disabled}" >/dev/null
az keyvault secret set --vault-name "$KV" --name MAIL-PASSWORD --value "${MAIL_PASS:-disabled}" >/dev/null

echo "==> Installing NGINX Ingress Controller..."
helm repo add ingress-nginx https://kubernetes.github.io/ingress-nginx >/dev/null
helm repo add jetstack https://charts.jetstack.io >/dev/null
helm repo update >/dev/null

helm upgrade --install ingress-nginx ingress-nginx/ingress-nginx \
  --namespace ingress-nginx --create-namespace \
  --set controller.service.annotations."service\.beta\.kubernetes\.io/azure-load-balancer-health-probe-request-path"=/healthz

echo "==> Installing cert-manager for Let's Encrypt TLS (*.smarthire.finbudi.com)..."
helm upgrade --install cert-manager jetstack/cert-manager \
  --namespace cert-manager --create-namespace \
  --set crds.enabled=true \
  --wait --timeout 5m

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
kubectl apply -f "$SCRIPT_DIR/../kubernetes/cert-manager-issuer.yaml"

echo "==> Waiting for Azure Public LoadBalancer IP..."
sleep 15
INGRESS_IP="$(kubectl get svc ingress-nginx-controller -n ingress-nginx -o jsonpath='{.status.loadBalancer.ingress[0].ip}')"
echo "=============================================================================="
echo "Ingress Public IP: ${INGRESS_IP:-PENDING — re-run: kubectl get svc -n ingress-nginx}"
echo "Add these A records in Namecheap DNS for finbudi.com:"
echo "  A   smarthire          -> $INGRESS_IP"
echo "  A   dev.smarthire      -> $INGRESS_IP"
echo "  A   qa.smarthire       -> $INGRESS_IP"
echo "  A   preprod.smarthire  -> $INGRESS_IP"
echo "=============================================================================="
