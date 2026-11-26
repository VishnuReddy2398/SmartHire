output "eks_cluster_name" {
  description = "EKS Cluster Name"
  value       = aws_eks_cluster.cluster.name
}

output "eks_cluster_endpoint" {
  description = "EKS Control Plane Endpoint"
  value       = aws_eks_cluster.cluster.endpoint
}

output "rds_endpoint" {
  description = "RDS PostgreSQL Endpoint"
  value       = aws_db_instance.postgres.endpoint
}

output "redis_endpoint" {
  description = "Redis Cache Cluster Primary Endpoint"
  value       = aws_elasticache_replication_group.redis.primary_endpoint_address
}

output "s3_resume_bucket" {
  description = "Candidate Resumes S3 Bucket Name"
  value       = aws_s3_bucket.resumes.bucket
}
