variable "aws_region" {
  type        = string
  default     = "eu-central-1"
  description = "AWS region for European latency compliance"
}

variable "environment" {
  type        = string
  default     = "prod"
  description = "Deployment environment name"
}

variable "vpc_cidr" {
  type        = string
  default     = "10.0.0.0/16"
  description = "Base CIDR block for VPC"
}

variable "eks_node_instance_type" {
  type        = string
  default     = "m6i.xlarge"
  description = "EC2 instance type for EKS managed node group"
}

variable "db_instance_class" {
  type        = string
  default     = "db.r6g.xlarge"
  description = "RDS PostgreSQL instance type"
}

variable "db_password" {
  type        = string
  default     = "ChangeMeInProdSecureSecret2026!"
  sensitive   = true
  description = "Database master administrator password"
}
