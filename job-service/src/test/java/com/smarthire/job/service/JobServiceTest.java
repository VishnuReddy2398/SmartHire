package com.smarthire.job.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.job.dto.JobCreateRequest;
import com.smarthire.job.dto.JobResponse;
import com.smarthire.job.entity.Job;
import com.smarthire.job.entity.JobStatus;
import com.smarthire.job.entity.JobType;
import com.smarthire.job.entity.OutboxEvent;
import com.smarthire.job.repository.JobRepository;
import com.smarthire.job.repository.OutboxEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobServiceTest {

    @Mock
    private JobRepository jobRepository;

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private JobService jobService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(jobService, "jobCreatedTopic", "job.created");
        ReflectionTestUtils.setField(jobService, "jobPublishedTopic", "job.published");
        ReflectionTestUtils.setField(jobService, "jobClosedTopic", "job.closed");
    }

    @Test
    @DisplayName("Should create job in DRAFT status and write outbox event in the same transaction")
    void testCreateJobWithOutboxEvent() {
        UUID companyId = UUID.randomUUID();
        JobCreateRequest request = new JobCreateRequest(
                "Senior Backend Engineer",
                "Building resilient microservices with Kafka & Spring Boot",
                List.of("Java", "Kafka", "PostgreSQL"),
                List.of("Docker", "Kubernetes"),
                "Berlin, Germany",
                JobType.FULL_TIME,
                5,
                10,
                BigDecimal.valueOf(95000),
                BigDecimal.valueOf(115000),
                "EUR"
        );

        UUID generatedId = UUID.randomUUID();
        when(jobRepository.save(any(Job.class))).thenAnswer(invocation -> {
            Job j = invocation.getArgument(0);
            j.setId(generatedId);
            return j;
        });

        JobResponse response = jobService.createJob(request, companyId);

        assertNotNull(response);
        assertEquals(JobStatus.DRAFT, response.status());
        assertEquals("Senior Backend Engineer", response.title());
        assertEquals(3, response.requiredSkills().size());

        // Verify Transactional Outbox event is persisted atomically
        verify(outboxEventRepository, times(1)).save(argThat(event ->
                "Job".equals(event.getAggregateType()) &&
                "JOB_CREATED".equals(event.getEventType()) &&
                "job.created".equals(event.getTopic()) &&
                !event.isPublished()
        ));
    }

    @Test
    @DisplayName("Should publish job and emit JOB_PUBLISHED outbox event")
    void testPublishJob() {
        UUID jobId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();

        Job existingJob = Job.builder()
                .id(jobId)
                .companyId(companyId)
                .title("Staff Java Engineer")
                .description("Distributed systems")
                .requiredSkills("Java,Kafka")
                .location("Munich")
                .jobType(JobType.FULL_TIME)
                .status(JobStatus.DRAFT)
                .build();

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(existingJob));
        when(jobRepository.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobResponse response = jobService.publishJob(jobId, companyId);

        assertEquals(JobStatus.ACTIVE, response.status());
        verify(outboxEventRepository, times(1)).save(argThat(event ->
                "JOB_PUBLISHED".equals(event.getEventType()) &&
                "job.published".equals(event.getTopic())
        ));
    }

    @Test
    @DisplayName("Should throw SecurityException when an unauthorized company tries to close a job")
    void testUnauthorizedJobClose() {
        UUID jobId = UUID.randomUUID();
        UUID ownerCompanyId = UUID.randomUUID();
        UUID maliciousCompanyId = UUID.randomUUID();

        Job existingJob = Job.builder()
                .id(jobId)
                .companyId(ownerCompanyId)
                .title("Java Architect")
                .status(JobStatus.ACTIVE)
                .build();

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(existingJob));

        assertThrows(SecurityException.class, () -> jobService.closeJob(jobId, maliciousCompanyId));
        verify(jobRepository, never()).save(any());
        verify(outboxEventRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should successfully close a job when owned by the company")
    void testCloseJobSuccess() {
        UUID jobId = UUID.randomUUID();
        UUID ownerCompanyId = UUID.randomUUID();

        Job existingJob = Job.builder()
                .id(jobId)
                .companyId(ownerCompanyId)
                .title("Staff Java Engineer")
                .status(JobStatus.ACTIVE)
                .build();

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(existingJob));
        when(jobRepository.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobResponse response = jobService.closeJob(jobId, ownerCompanyId);

        assertEquals(JobStatus.CLOSED, response.status());
        verify(outboxEventRepository, times(1)).save(argThat(event ->
                "JOB_CLOSED".equals(event.getEventType()) &&
                "job.closed".equals(event.getTopic())
        ));
    }

    @Test
    @DisplayName("Should throw SecurityException when an unauthorized company tries to publish a job")
    void testUnauthorizedJobPublish() {
        UUID jobId = UUID.randomUUID();
        UUID ownerCompanyId = UUID.randomUUID();
        UUID maliciousCompanyId = UUID.randomUUID();

        Job existingJob = Job.builder()
                .id(jobId)
                .companyId(ownerCompanyId)
                .title("Java Architect")
                .status(JobStatus.DRAFT)
                .build();

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(existingJob));

        assertThrows(SecurityException.class, () -> jobService.publishJob(jobId, maliciousCompanyId));
        verify(jobRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should get job by ID or throw IllegalArgumentException if not found")
    void testGetJobById() {
        UUID jobId = UUID.randomUUID();
        Job existingJob = Job.builder()
                .id(jobId)
                .companyId(UUID.randomUUID())
                .title("Cloud Engineer")
                .requiredSkills("AWS,Terraform")
                .status(JobStatus.ACTIVE)
                .build();

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(existingJob));

        JobResponse resp = jobService.getJob(jobId);
        assertNotNull(resp);
        assertEquals("Cloud Engineer", resp.title());

        when(jobRepository.findById(any())).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> jobService.getJob(UUID.randomUUID()));
    }

    @Test
    @DisplayName("Should return paged active jobs and company jobs")
    void testGetActiveAndCompanyJobs() {
        UUID companyId = UUID.randomUUID();
        Job job = Job.builder().id(UUID.randomUUID()).companyId(companyId).title("Backend").requiredSkills("Java").status(JobStatus.ACTIVE).build();
        var pageReq = org.springframework.data.domain.PageRequest.of(0, 10);
        when(jobRepository.findByStatus(JobStatus.ACTIVE, pageReq)).thenReturn(new org.springframework.data.domain.PageImpl<>(java.util.List.of(job)));
        when(jobRepository.findByCompanyId(companyId, pageReq)).thenReturn(new org.springframework.data.domain.PageImpl<>(java.util.List.of(job)));

        assertEquals(1, jobService.getActiveJobs(pageReq).getTotalElements());
        assertEquals(1, jobService.getCompanyJobs(companyId, pageReq).getTotalElements());
    }

    @Test
    @DisplayName("Idempotency: Republishing an active job or re-closing a closed job skips duplicate outbox events")
    void testIdempotentLifecycleTransitions() {
        UUID jobId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        Job activeJob = Job.builder().id(jobId).companyId(companyId).title("Staff").status(JobStatus.ACTIVE).build();
        when(jobRepository.findById(jobId)).thenReturn(Optional.of(activeJob));

        JobResponse pubResp = jobService.publishJob(jobId, companyId);
        assertEquals(JobStatus.ACTIVE, pubResp.status());

        Job closedJob = Job.builder().id(jobId).companyId(companyId).title("Staff").status(JobStatus.CLOSED).build();
        when(jobRepository.findById(jobId)).thenReturn(Optional.of(closedJob));

        JobResponse closeResp = jobService.closeJob(jobId, companyId);
        assertEquals(JobStatus.CLOSED, closeResp.status());
        verify(outboxEventRepository, never()).save(any());
    }

    @Test
    @DisplayName("CR-012: Block non-owner from reading DRAFT job while allowing owner and ADMIN")
    void testDraftJobAccessControl() {
        UUID jobId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        Job draftJob = Job.builder()
                .id(jobId)
                .companyId(ownerId)
                .title("Secret Role")
                .requiredSkills("Java")
                .status(JobStatus.DRAFT)
                .build();
        when(jobRepository.findById(jobId)).thenReturn(Optional.of(draftJob));

        assertThrows(SecurityException.class, () -> jobService.getJob(jobId, strangerId, "RECRUITER"));
        assertThrows(SecurityException.class, () -> jobService.getJob(jobId, null, null));
        assertEquals("Secret Role", jobService.getJob(jobId, ownerId, "RECRUITER").title());
        assertEquals("Secret Role", jobService.getJob(jobId, strangerId, "ADMIN").title());
    }
}
