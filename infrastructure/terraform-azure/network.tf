# =============================================================================
# network.tf — Hub-and-Spoke Virtual Networks (VNets), Subnets, Peering & NSGs
# =============================================================================
# NETWORKING CONCEPTS IN SIMPLE TERMS:
#
# 1. What is a VNet (Virtual Network)?
#    Your private, isolated software-defined network inside Azure. Think of it
#    like owning a private office building with its own internal phone numbers
#    (private IP addresses like 10.20.x.x that cannot be reached directly from
#    the internet unless you expose a LoadBalancer/Firewall).
#
# 2. What is CIDR notation (e.g. 10.20.0.0/16 vs 10.20.16.0/24)?
#    An IPv4 address has 32 bits. `/N` locks the first N bits as the network prefix,
#    leaving (32 - N) bits for IP addresses:
#      - `/16` => 2^16 = 65,536 IPs  (used for large VNets)
#      - `/20` => 2^12 =  4,096 IPs  (used for AKS worker nodes)
#      - `/24` => 2^8  =    256 IPs  (used for smaller subnets; Azure reserves 5 IPs
#                                     per subnet for gateway/DNS, leaving 251 usable!)
#
# 3. Why Hub-and-Spoke (2 VNets instead of 1)?
#    Enterprise best practice!
#      - Hub VNet   (`10.10.0.0/16`) = shared security/firewall/bastion entry point
#      - Spoke VNet (`10.20.0.0/16`) = SmartHire application workloads (AKS, Ingress, Data)
#    CRITICAL RULE: Hub (`10.10.x.x`), Spoke (`10.20.x.x`), and K8s Service CIDR
#    (`10.240.0.0/16` in main.tf) MUST NEVER OVERLAP, otherwise VNet Peering fails!
#
# 4. What is a Subnet?
#    A smaller room sliced inside a VNet so different tiers get separate rules
#    (e.g., Ingress room vs AKS Nodes room vs Database room).
#
# 5. What is an NSG (Network Security Group)?
#    A stateful Layer-4 firewall attached to a subnet. Rules run lowest `priority`
#    number FIRST (`100` runs before `4096`). If `100` matches, checking stops!
# =============================================================================

# -----------------------------------------------------------------------------
# PART 1: HUB VNET (Shared Security & Management Network — 10.10.0.0/16)
# -----------------------------------------------------------------------------
resource "azurerm_virtual_network" "hub" {
  name                = "vnet-hub-${var.environment}"             # Name: "vnet-hub-prod"
  location            = azurerm_resource_group.rg.location        # Same Azure region as RG ("eastus")
  resource_group_name = azurerm_resource_group.rg.name            # Placed inside "rg-smarthire-prod"
  address_space       = ["10.10.0.0/16"]                          # 65,536 private IPs: 10.10.0.0 -> 10.10.255.255
  tags                = local.tags                                # Inherited FinOps tags from providers.tf
}

# Dedicated Hub subnet for Azure Firewall (MUST be named literally "AzureFirewallSubnet" by Azure)
resource "azurerm_subnet" "hub_firewall" {
  name                 = "AzureFirewallSubnet"                    # Mandatory Azure name if you enable Azure Firewall
  resource_group_name  = azurerm_resource_group.rg.name
  virtual_network_name = azurerm_virtual_network.hub.name
  address_prefixes     = ["10.10.1.0/24"]                         # 256 IPs: 10.10.1.0 -> 10.10.1.255 (251 usable)
}

# Hub subnet reserved for management / jumpbox / Azure Bastion / self-hosted CI runners
resource "azurerm_subnet" "hub_mgmt" {
  name                 = "snet-hub-mgmt"
  resource_group_name  = azurerm_resource_group.rg.name
  virtual_network_name = azurerm_virtual_network.hub.name
  address_prefixes     = ["10.10.2.0/24"]                         # 256 IPs: 10.10.2.0 -> 10.10.2.255 (251 usable)
}

# -----------------------------------------------------------------------------
# PART 2: SPOKE VNET (Application Workload Network — 10.20.0.0/16)
# -----------------------------------------------------------------------------
resource "azurerm_virtual_network" "spoke" {
  name                = "vnet-${local.prefix}"                    # Name: "vnet-smarthire-prod"
  location            = azurerm_resource_group.rg.location
  resource_group_name = azurerm_resource_group.rg.name
  address_space       = ["10.20.0.0/16"]                          # 65,536 IPs: 10.20.0.0 -> 10.20.255.255 (does NOT overlap Hub!)
  tags                = local.tags
}

# Subnet 2A: AKS Worker VMs + Azure LoadBalancer IPs sit here (`10.20.0.0` -> `10.20.15.255`)
resource "azurerm_subnet" "aks_nodes" {
  name                 = "snet-aks-nodes"
  resource_group_name  = azurerm_resource_group.rg.name
  virtual_network_name = azurerm_virtual_network.spoke.name
  address_prefixes     = ["10.20.0.0/20"]                         # 4,096 IPs (large range so AKS node pools can autoscale cleanly)
}

# Subnet 2B: Reserved subnet for dedicated Ingress / App Gateway tier (`10.20.16.0` -> `10.20.16.255`)
resource "azurerm_subnet" "ingress" {
  name                 = "snet-ingress"
  resource_group_name  = azurerm_resource_group.rg.name
  virtual_network_name = azurerm_virtual_network.spoke.name
  address_prefixes     = ["10.20.16.0/24"]                        # 256 IPs (carved cleanly AFTER 10.20.15.255!)
}

# Subnet 2C: Isolated Data Tier (`10.20.20.0` -> `10.20.20.255`) for Managed Postgres Flexible Server
resource "azurerm_subnet" "data" {
  name                 = "snet-data"
  resource_group_name  = azurerm_resource_group.rg.name
  virtual_network_name = azurerm_virtual_network.spoke.name
  address_prefixes     = ["10.20.20.0/24"]                        # 256 private IPs (no public internet route)

  # Gives Azure Database for PostgreSQL exclusive permission to inject a private NIC into this subnet
  delegation {
    name = "postgres-delegation"
    service_delegation {
      name = "Microsoft.DBforPostgreSQL/flexibleServers"
      actions = [
        "Microsoft.Network/virtualNetworks/subnets/join/action"
      ]
    }
  }
}

# -----------------------------------------------------------------------------
# PART 3: BIDIRECTIONAL VNET PEERING (High-Speed Private Backbone Hub <-> Spoke)
# -----------------------------------------------------------------------------
# Azure VNet Peering requires TWO links (A -> B and B -> A) to route privately
# over Microsoft's backbone fiber with low latency and zero public internet hops.
resource "azurerm_virtual_network_peering" "hub_to_spoke" {
  name                         = "peer-hub-to-${local.prefix}"
  resource_group_name          = azurerm_resource_group.rg.name
  virtual_network_name         = azurerm_virtual_network.hub.name
  remote_virtual_network_id    = azurerm_virtual_network.spoke.id # Link Hub -> Spoke
  allow_virtual_network_access = true                             # Enables Hub resources to talk to Spoke resources
  allow_forwarded_traffic      = true                             # Lets Hub Firewall forward inspected traffic into Spoke
}

resource "azurerm_virtual_network_peering" "spoke_to_hub" {
  name                         = "peer-${local.prefix}-to-hub"
  resource_group_name          = azurerm_resource_group.rg.name
  virtual_network_name         = azurerm_virtual_network.spoke.name
  remote_virtual_network_id    = azurerm_virtual_network.hub.id   # Link Spoke -> Hub
  allow_virtual_network_access = true
  allow_forwarded_traffic      = true
}

# -----------------------------------------------------------------------------
# PART 4: NETWORK SECURITY GROUPS (Subnet-Level Stateful Firewalls)
# -----------------------------------------------------------------------------

# NSG 4A: Public Ingress Subnet Firewall (HTTPS/HTTP + LoadBalancer probes ONLY)
resource "azurerm_network_security_group" "ingress_nsg" {
  name                = "nsg-ingress-${local.prefix}"
  location            = azurerm_resource_group.rg.location
  resource_group_name = azurerm_resource_group.rg.name
  tags                = local.tags

  # Priority 100: Allow encrypted HTTPS web traffic from Internet (`smarthire.finbudi.com`)
  security_rule {
    name                       = "AllowHTTPSInbound"
    priority                   = 100
    direction                  = "Inbound"
    access                     = "Allow"
    protocol                   = "Tcp"
    source_port_range          = "*"
    destination_port_range     = "443"
    source_address_prefix      = "Internet"
    destination_address_prefix = "*"
  }

  # Priority 110: Allow port 80 (HTTP) strictly for Let's Encrypt cert-manager TLS verification & HTTP->HTTPS redirect
  security_rule {
    name                       = "AllowHTTPInboundForTLSChallenge"
    priority                   = 110
    direction                  = "Inbound"
    access                     = "Allow"
    protocol                   = "Tcp"
    source_port_range          = "*"
    destination_port_range     = "80"
    source_address_prefix      = "Internet"
    destination_address_prefix = "*"
  }

  # Priority 120: Allow Azure's internal LoadBalancer health-probe IP tag so Azure knows Ingress is alive
  security_rule {
    name                       = "AllowAzureLoadBalancerInbound"
    priority                   = 120
    direction                  = "Inbound"
    access                     = "Allow"
    protocol                   = "*"
    source_port_range          = "*"
    destination_port_range     = "*"
    source_address_prefix      = "AzureLoadBalancer"
    destination_address_prefix = "*"
  }

  # Priority 4096 (Catch-all): Block every other port (SSH 22, RDP 3389, DB ports, etc.) from entering!
  security_rule {
    name                       = "DenyAllOtherInbound"
    priority                   = 4096
    direction                  = "Inbound"
    access                     = "Deny"
    protocol                   = "*"
    source_port_range          = "*"
    destination_port_range     = "*"
    source_address_prefix      = "*"
    destination_address_prefix = "*"
  }
}

# NSG 4B: AKS Nodes Subnet Firewall (Allows Internet 80/443 to Ingress LB + internal VNet traffic to ports 8080-8087)
resource "azurerm_network_security_group" "aks_nsg" {
  name                = "nsg-aks-${local.prefix}"
  location            = azurerm_resource_group.rg.location
  resource_group_name = azurerm_resource_group.rg.name
  tags                = local.tags

  # Priority 100: Allow HTTPS (443) and HTTP (80, Let's Encrypt ACME HTTP-01) from Internet to Ingress LoadBalancer IP
  security_rule {
    name                       = "AllowIngressWebFromInternet"
    priority                   = 100
    direction                  = "Inbound"
    access                     = "Allow"
    protocol                   = "Tcp"
    source_port_range          = "*"
    destination_port_ranges    = ["80", "443"]
    source_address_prefix      = "Internet"
    destination_address_prefix = "*"
  }

  # Priority 110: Only traffic from inside our VirtualNetwork can reach internal Spring Boot ports 8080-8087
  security_rule {
    name                       = "AllowFromIngressAndVNet"
    priority                   = 110
    direction                  = "Inbound"
    access                     = "Allow"
    protocol                   = "Tcp"
    source_port_range          = "*"
    destination_port_ranges    = ["80", "443", "8080-8087"]
    source_address_prefix      = "VirtualNetwork"
    destination_address_prefix = "10.20.0.0/20"
  }

  # Priority 120: Allows Azure Load Balancer probes & Ingress public traffic into AKS node endpoints
  security_rule {
    name                       = "AllowAzureLoadBalancer"
    priority                   = 120
    direction                  = "Inbound"
    access                     = "Allow"
    protocol                   = "*"
    source_port_range          = "*"
    destination_port_range     = "*"
    source_address_prefix      = "AzureLoadBalancer"
    destination_address_prefix = "*"
  }
}

# NSG 4C: Private Data Tier Firewall (Zero-Trust: ONLY AKS nodes `10.20.0.0/20` can reach DB/Redis/Kafka/ES!)
resource "azurerm_network_security_group" "data_nsg" {
  name                = "nsg-data-${local.prefix}"
  location            = azurerm_resource_group.rg.location
  resource_group_name = azurerm_resource_group.rg.name
  tags                = local.tags

  # Priority 100: Allow ONLY AKS subnet (`10.20.0.0/20`) onto exact data ports inside `snet-data` (`10.20.20.0/24`):
  #   5432 = PostgreSQL | 6379 = Redis | 9092 = Kafka | 5672 = RabbitMQ | 9200 = Elasticsearch
  security_rule {
    name                       = "AllowDataPortsFromAKSOnly"
    priority                   = 100
    direction                  = "Inbound"
    access                     = "Allow"
    protocol                   = "Tcp"
    source_port_range          = "*"
    destination_port_ranges    = ["5432", "6379", "9092", "5672", "9200"]
    source_address_prefix      = "10.20.0.0/20"
    destination_address_prefix = "10.20.20.0/24"
  }

  # Priority 4096: Deny ANY other source IP or port trying to touch the Data subnet
  security_rule {
    name                       = "DenyAllOtherDataInbound"
    priority                   = 4096
    direction                  = "Inbound"
    access                     = "Deny"
    protocol                   = "*"
    source_port_range          = "*"
    destination_port_range     = "*"
    source_address_prefix      = "*"
    destination_address_prefix = "*"
  }
}

# -----------------------------------------------------------------------------
# PART 5: BIND EACH NSG FIREWALL TO ITS SUBNET
# -----------------------------------------------------------------------------
resource "azurerm_subnet_network_security_group_association" "ingress" {
  subnet_id                 = azurerm_subnet.ingress.id
  network_security_group_id = azurerm_network_security_group.ingress_nsg.id
}

resource "azurerm_subnet_network_security_group_association" "aks" {
  subnet_id                 = azurerm_subnet.aks_nodes.id
  network_security_group_id = azurerm_network_security_group.aks_nsg.id
}

resource "azurerm_subnet_network_security_group_association" "data" {
  subnet_id                 = azurerm_subnet.data.id
  network_security_group_id = azurerm_network_security_group.data_nsg.id
}
