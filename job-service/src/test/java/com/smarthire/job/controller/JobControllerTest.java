package com.smarthire.job.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.job.dto.JobCreateRequest;
import com.smarthire.job.dto.JobResponse;
import com.smarthire.job.entity.JobStatus;
import com.smarthire.job.entity.JobType;
import com.smarthire.job.exception.GlobalExceptionHandler;
import com.smarthire.job.service.JobService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class JobControllerTest {

    private MockMvc mockMvc;

    @Mock
    private JobService jobService;

    @InjectMocks
    private JobController jobController;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(jobController)
                .setCustomArgumentResolvers(new org.springframework.data.web.PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/jobs should return 201 Created on valid job creation")
    void testCreateJobSuccess() throws Exception {
        UUID companyId = UUID.randomUUID();
        JobCreateRequest request = new JobCreateRequest(
                "Lead Java Architect",
                "Design scalable distributed cloud microservices",
                List.of("Java", "Spring Boot", "Kafka"),
                List.of("Kubernetes", "AWS"),
                "Munich, Germany",
                JobType.FULL_TIME,
                7,
                12,
                BigDecimal.valueOf(110000),
                BigDecimal.valueOf(135000),
                "EUR"
        );

        JobResponse response = new JobResponse(
                UUID.randomUUID(),
                companyId,
                "Lead Java Architect",
                "Design scalable distributed cloud microservices",
                List.of("Java", "Spring Boot", "Kafka"),
                List.of("Kubernetes", "AWS"),
                "Munich, Germany",
                JobType.FULL_TIME,
                7,
                12,
                BigDecimal.valueOf(110000),
                BigDecimal.valueOf(135000),
                "EUR",
                JobStatus.DRAFT,
                Instant.now(),
                Instant.now()
        );

        when(jobService.createJob(any(JobCreateRequest.class), eq(companyId))).thenReturn(response);

        mockMvc.perform(post("/api/jobs")
                        .header("X-User-Id", companyId.toString())
                        .header("X-User-Role", "RECRUITER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Lead Java Architect"))
                .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    @DisplayName("POST /api/jobs should return 403 Forbidden when CANDIDATE attempts to create job")
    void testCreateJobForbiddenForCandidate() throws Exception {
        UUID userId = UUID.randomUUID();
        JobCreateRequest request = new JobCreateRequest(
                "Lead Java Architect",
                "Design scalable distributed cloud microservices",
                List.of("Java"), List.of(), "Munich", JobType.FULL_TIME,
                5, 10, null, null, "EUR"
        );

        mockMvc.perform(post("/api/jobs")
                        .header("X-User-Id", userId.toString())
                        .header("X-User-Role", "CANDIDATE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(jobService, never()).createJob(any(), any());
    }

    @Test
    @DisplayName("PUT /api/jobs/{id}/publish should return 200 OK")
    void testPublishJobSuccess() throws Exception {
        UUID jobId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();

        JobResponse response = new JobResponse(
                jobId, companyId, "Title", "Desc", List.of("Java"), List.of(),
                "Berlin", JobType.FULL_TIME, 5, 8, null, null, "EUR",
                JobStatus.ACTIVE, Instant.now(), Instant.now()
        );

        when(jobService.publishJob(jobId, companyId)).thenReturn(response);

        mockMvc.perform(put("/api/jobs/" + jobId + "/publish")
                        .header("X-User-Id", companyId.toString())
                        .header("X-User-Role", "RECRUITER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    @DisplayName("PUT /api/jobs/{id}/close should return 403 Forbidden when unauthorized company tries to close")
    void testCloseJobUnauthorized() throws Exception {
        UUID jobId = UUID.randomUUID();
        UUID otherCompanyId = UUID.randomUUID();

        when(jobService.closeJob(jobId, otherCompanyId))
                .thenThrow(new SecurityException("Unauthorized: company does not own this job"));

        mockMvc.perform(put("/api/jobs/" + jobId + "/close")
                        .header("X-User-Id", otherCompanyId.toString())
                        .header("X-User-Role", "RECRUITER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Unauthorized: company does not own this job"));
    }

    @Test
    @DisplayName("GET /api/jobs/{id} should return 404 Not Found when job does not exist")
    void testGetJobNotFound() throws Exception {
        UUID jobId = UUID.randomUUID();

        when(jobService.getJob(eq(jobId), any(), any()))
                .thenThrow(new com.smarthire.job.exception.ResourceNotFoundException("Job not found: " + jobId));

        mockMvc.perform(get("/api/jobs/" + jobId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("GET /api/jobs should return 200 with paged active jobs")
    void testListJobs() throws Exception {
        when(jobService.getActiveJobs(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 10), 0));

        mockMvc.perform(get("/api/jobs"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("GET /api/jobs/company should return company jobs for RECRUITER and 403 for CANDIDATE")
    void testListCompanyJobs() throws Exception {
        UUID companyId = UUID.randomUUID();
        when(jobService.getCompanyJobs(eq(companyId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 10), 0));

        mockMvc.perform(get("/api/jobs/company")
                        .header("X-User-Id", companyId.toString())
                        .header("X-User-Role", "RECRUITER"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/jobs/company")
                        .header("X-User-Id", companyId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Hardening: Clamp oversized page size (>100) to 100 on GET /api/jobs")
    void testListJobsClampsOversizedPageSize() throws Exception {
        when(jobService.getActiveJobs(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), org.springframework.data.domain.PageRequest.of(0, 100), 0));

        mockMvc.perform(get("/api/jobs?page=0&size=50000"))
                .andExpect(status().isOk());

        org.mockito.ArgumentCaptor<Pageable> captor = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(jobService).getActiveJobs(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(100, captor.getValue().getPageSize());
    }

    @Test
    @DisplayName("POST /api/jobs should return 400 Validation Failed when required fields are blank")
    void testCreateJobValidationFailed() throws Exception {
        JobCreateRequest invalidReq = new JobCreateRequest(
                "", "", List.of(), List.of(), "", JobType.FULL_TIME,
                null, null, null, null, "EUR"
        );

        mockMvc.perform(post("/api/jobs")
                        .header("X-User-Id", UUID.randomUUID().toString())
                        .header("X-User-Role", "RECRUITER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Validation Failed"))
                .andExpect(jsonPath("$.validationErrors").isMap());
    }
}
