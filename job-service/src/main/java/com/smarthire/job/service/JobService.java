package com.smarthire.job.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.job.dto.JobCreateRequest;
import com.smarthire.job.dto.JobResponse;
import com.smarthire.job.entity.Job;
import com.smarthire.job.entity.JobStatus;
import com.smarthire.job.entity.OutboxEvent;
import com.smarthire.job.exception.ResourceNotFoundException;
import com.smarthire.job.repository.JobRepository;
import com.smarthire.job.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: TRANSACTIONAL OUTBOX PATTERN
 * ====================================================================================
 * 
 * 1. PROBLEM SOLVED (DUAL-WRITE HAZARD):
 *    - In microservice architectures, updating a local database and publishing a Kafka message
 *      in the same method can result in split-brain data inconsistency:
 *        * If the database commit succeeds but Kafka broker is down -> event lost forever.
 *        * If Kafka publish succeeds but database transaction rolls back -> phantom event sent.
 * 
 * 2. PATTERN MECHANISM:
 *    - Instead of directly publishing to Kafka in the request thread, this service writes both
 *      the business entity (Job) AND an `OutboxEvent` record in the EXACT SAME local database transaction.
 *    - Atomicity: PostgreSQL ACID guarantees that either BOTH the job and outbox record exist,
 *      or NEITHER exists.
 * 
 * 3. ASYNCHRONOUS RELAY:
 *    - An independent background worker (OutboxPublisher) polls un-published outbox records
 *      and relays them to Kafka brokers with guaranteed at-least-once delivery.
 * ====================================================================================
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JobService {

    private final JobRepository jobRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    @Value("${kafka.topics.job-created:job.created}")
    private String jobCreatedTopic;

    @Value("${kafka.topics.job-published:job.published}")
    private String jobPublishedTopic;

    @Value("${kafka.topics.job-closed:job.closed}")
    private String jobClosedTopic;

    @Transactional
    public JobResponse createJob(JobCreateRequest req, UUID companyId) {
        Job job = Job.builder()
                .companyId(companyId)
                .title(req.title())
                .description(req.description())
                // Normalize comma-delimited skills so keyword queries in search-service match consistently.
                .requiredSkills(req.requiredSkills() != null ? String.join(",", req.requiredSkills()) : "")
                .niceToHaveSkills(req.niceToHaveSkills() != null ? String.join(",", req.niceToHaveSkills()) : "")
                .location(req.location())
                .jobType(req.jobType())
                .experienceMinYears(req.experienceMinYears())
                .experienceMaxYears(req.experienceMaxYears())
                .salaryMin(req.salaryMin())
                .salaryMax(req.salaryMax())
                .currency(req.currency() != null ? req.currency() : "USD")
                .status(JobStatus.DRAFT)
                .build();

        job = jobRepository.save(job);

        // Transactional Outbox pattern: Write event in SAME database transaction
        recordOutboxEvent(job.getId(), "Job", "JOB_CREATED", jobCreatedTopic, mapToResponse(job));

        log.info("Created job: id={}, title={}, companyId={}", job.getId(), job.getTitle(), companyId);
        return mapToResponse(job);
    }

    @Transactional
    public JobResponse publishJob(UUID jobId, UUID companyId) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + jobId));

        if (!job.getCompanyId().equals(companyId)) {
            throw new SecurityException("Unauthorized: company does not own this job");
        }
        // Idempotent guard: skip duplicate DB writes and Kafka re-indexing if already active.
        if (job.getStatus() == JobStatus.ACTIVE) {
            return mapToResponse(job);
        }

        job.setStatus(JobStatus.ACTIVE);
        job = jobRepository.save(job);

        recordOutboxEvent(job.getId(), "Job", "JOB_PUBLISHED", jobPublishedTopic, mapToResponse(job));
        log.info("Published job: id={}", jobId);

        return mapToResponse(job);
    }

    @Transactional
    public JobResponse closeJob(UUID jobId, UUID companyId) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + jobId));

        if (!job.getCompanyId().equals(companyId)) {
            throw new SecurityException("Unauthorized: company does not own this job");
        }
        // Idempotent guard: avoid duplicate search-index deletes when closing an already closed job.
        if (job.getStatus() == JobStatus.CLOSED) {
            return mapToResponse(job);
        }

        job.setStatus(JobStatus.CLOSED);
        job = jobRepository.save(job);

        recordOutboxEvent(job.getId(), "Job", "JOB_CLOSED", jobClosedTopic, Map.of("jobId", jobId.toString()));
        return mapToResponse(job);
    }

    // Read-only transaction avoids Hibernate dirty-checking snapshot allocation under heavy catalog traffic.
    @Transactional(readOnly = true)
    public JobResponse getJob(UUID jobId) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + jobId));
        return mapToResponse(job);
    }

    @Transactional(readOnly = true)
    public JobResponse getJob(UUID jobId, UUID requesterId, String role) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + jobId));
        boolean isOwner = requesterId != null && requesterId.equals(job.getCompanyId());
        boolean isAdmin = "ADMIN".equalsIgnoreCase(role);
        if (job.getStatus() != JobStatus.ACTIVE && !isOwner && !isAdmin) {
            throw new SecurityException("Unauthorized: draft or closed job postings are restricted to their owner");
        }
        return mapToResponse(job);
    }

    @Transactional(readOnly = true)
    public Page<JobResponse> getActiveJobs(Pageable pageable) {
        return jobRepository.findByStatus(JobStatus.ACTIVE, pageable).map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public Page<JobResponse> getCompanyJobs(UUID companyId, Pageable pageable) {
        return jobRepository.findByCompanyId(companyId, pageable).map(this::mapToResponse);
    }

    private void recordOutboxEvent(UUID aggregateId, String aggregateType, String eventType, String topic, Object payload) {
        try {
            String payloadJson = objectMapper.writeValueAsString(payload);
            OutboxEvent outboxEvent = OutboxEvent.builder()
                    .aggregateId(aggregateId)
                    .aggregateType(aggregateType)
                    .eventType(eventType)
                    .topic(topic)
                    .payload(payloadJson)
                    .published(false)
                    .build();
            outboxEventRepository.save(outboxEvent);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize outbox event payload", e);
        }
    }

    private JobResponse mapToResponse(Job job) {
        List<String> required = (job.getRequiredSkills() != null && !job.getRequiredSkills().isBlank())
                ? Arrays.asList(job.getRequiredSkills().split(","))
                : Collections.emptyList();
        List<String> niceToHave = (job.getNiceToHaveSkills() != null && !job.getNiceToHaveSkills().isBlank())
                ? Arrays.asList(job.getNiceToHaveSkills().split(","))
                : Collections.emptyList();

        return new JobResponse(
                job.getId(),
                job.getCompanyId(),
                job.getTitle(),
                job.getDescription(),
                required,
                niceToHave,
                job.getLocation(),
                job.getJobType(),
                job.getExperienceMinYears(),
                job.getExperienceMaxYears(),
                job.getSalaryMin(),
                job.getSalaryMax(),
                job.getCurrency(),
                job.getStatus(),
                job.getCreatedAt(),
                job.getUpdatedAt()
        );
    }
}
