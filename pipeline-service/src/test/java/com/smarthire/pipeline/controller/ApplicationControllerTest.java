package com.smarthire.pipeline.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.pipeline.dto.ApplicationResponse;
import com.smarthire.pipeline.dto.ApplyRequest;
import com.smarthire.pipeline.dto.StatusTransitionRequest;
import com.smarthire.pipeline.entity.Application;
import com.smarthire.pipeline.entity.ApplicationEvent;
import com.smarthire.pipeline.entity.ApplicationStatus;
import com.smarthire.pipeline.exception.GlobalExceptionHandler;
import com.smarthire.pipeline.repository.ApplicationRepository;
import com.smarthire.pipeline.saga.PipelineSagaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class ApplicationControllerTest {

    private MockMvc mockMvc;

    @Mock
    private PipelineSagaService sagaService;

    @Mock
    private ApplicationRepository applicationRepository;

    @InjectMocks
    private ApplicationController applicationController;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(applicationController)
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/applications/apply should return 201 Created for CANDIDATE")
    void testApplySuccess() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        ApplyRequest req = new ApplyRequest(jobId, companyId);

        ApplicationResponse resp = new ApplicationResponse(
                UUID.randomUUID(), jobId, candidateId, companyId,
                ApplicationStatus.APPLIED, null, null, null,
                Instant.now(), Instant.now()
        );

        when(sagaService.applyForJob(any(), eq(candidateId), any())).thenReturn(resp);

        mockMvc.perform(post("/api/applications/apply")
                        .header("X-User-Id", candidateId.toString())
                        .header("X-User-Role", "CANDIDATE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.jobId").value(jobId.toString()));
    }

    @Test
    @DisplayName("POST /api/applications/apply should return 403 Forbidden for RECRUITER")
    void testApplyForbiddenForRecruiter() throws Exception {
        ApplyRequest req = new ApplyRequest(UUID.randomUUID(), UUID.randomUUID());

        mockMvc.perform(post("/api/applications/apply")
                        .header("X-User-Id", UUID.randomUUID().toString())
                        .header("X-User-Role", "RECRUITER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(sagaService, never()).applyForJob(any(), any());
    }

    @Test
    @DisplayName("PUT /api/applications/{id}/status should return 200 OK on valid status transition")
    void testTransitionStatusSuccess() throws Exception {
        UUID appId = UUID.randomUUID();
        UUID recruiterId = UUID.randomUUID();
        StatusTransitionRequest req = new StatusTransitionRequest(ApplicationStatus.SHORTLISTED, "Top test results");

        ApplicationResponse resp = new ApplicationResponse(
                appId, UUID.randomUUID(), UUID.randomUUID(), recruiterId,
                ApplicationStatus.SHORTLISTED, 92, "Match", null,
                Instant.now(), Instant.now()
        );

        when(sagaService.transitionStatus(eq(appId), eq(ApplicationStatus.SHORTLISTED), eq("Top test results"), eq("RECRUITER"), eq(recruiterId)))
                .thenReturn(resp);

        mockMvc.perform(put("/api/applications/" + appId + "/status")
                        .header("X-User-Id", recruiterId.toString())
                        .header("X-User-Role", "RECRUITER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHORTLISTED"));
    }

    @Test
    @DisplayName("GET /api/applications/job/{jobId} should return paged applications scoped to company for recruiters")
    void testGetApplicationsForJob() throws Exception {
        UUID jobId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        Application app = Application.builder()
                .id(UUID.randomUUID())
                .jobId(jobId)
                .candidateId(UUID.randomUUID())
                .companyId(companyId)
                .status(ApplicationStatus.APPLIED)
                .build();

        when(applicationRepository.findByJobIdAndCompanyId(eq(jobId), eq(companyId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(app), PageRequest.of(0, 10), 1));
        when(sagaService.mapToResponse(any())).thenCallRealMethod();

        mockMvc.perform(get("/api/applications/job/" + jobId)
                        .header("X-User-Id", companyId.toString())
                        .header("X-User-Role", "RECRUITER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].jobId").value(jobId.toString()));
    }

    @Test
    @DisplayName("GET /api/applications/company/mine should return company applications for recruiters")
    void testGetCompanyApplications() throws Exception {
        UUID companyId = UUID.randomUUID();
        Application app = Application.builder()
                .id(UUID.randomUUID())
                .jobId(UUID.randomUUID())
                .candidateId(UUID.randomUUID())
                .companyId(companyId)
                .status(ApplicationStatus.SHORTLISTED)
                .build();

        when(applicationRepository.findByCompanyId(eq(companyId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(app), PageRequest.of(0, 50), 1));
        when(sagaService.mapToResponse(any())).thenCallRealMethod();

        mockMvc.perform(get("/api/applications/company/mine")
                        .header("X-User-Id", companyId.toString())
                        .header("X-User-Role", "RECRUITER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("SHORTLISTED"));
    }

    @Test
    @DisplayName("GET /api/applications/{id}/events should return timeline history to owner")
    void testGetApplicationHistory() throws Exception {
        UUID appId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        ApplicationEvent event = ApplicationEvent.builder()
                .id(UUID.randomUUID())
                .applicationId(appId)
                .fromStatus(null)
                .toStatus(ApplicationStatus.APPLIED)
                .triggeredBy("CANDIDATE")
                .reason("Submitted")
                .createdAt(Instant.now())
                .build();

        when(sagaService.getApplicationHistory(appId, userId, "CANDIDATE"))
                .thenReturn(List.of(event));

        mockMvc.perform(get("/api/applications/" + appId + "/events")
                        .header("X-User-Id", userId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].toStatus").value("APPLIED"))
                .andExpect(jsonPath("$[0].triggeredBy").value("CANDIDATE"));
    }

    @Test
    @DisplayName("GET /api/applications/candidate/mine should return candidate applications with clamped page size")
    void testGetMyApplicationsAndPageClamp() throws Exception {
        UUID candId = UUID.randomUUID();
        when(applicationRepository.findByCandidateId(eq(candId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 100), 0));

        mockMvc.perform(get("/api/applications/candidate/mine?size=9999")
                        .header("X-User-Id", candId.toString()))
                .andExpect(status().isOk());

        org.mockito.ArgumentCaptor<Pageable> captor = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(applicationRepository).findByCandidateId(eq(candId), captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(100, captor.getValue().getPageSize());
    }
}
