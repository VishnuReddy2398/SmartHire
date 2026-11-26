package com.smarthire.search.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.search.document.CandidateDocument;
import com.smarthire.search.document.JobDocument;
import com.smarthire.search.service.SearchService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class SearchControllerTest {

    private MockMvc mockMvc;

    @Mock
    private SearchService searchService;

    @InjectMocks
    private SearchController searchController;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(searchController)
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new com.smarthire.search.exception.GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/search/jobs should return 200 with paginated jobs matching query")
    void testSearchJobs() throws Exception {
        JobDocument job = JobDocument.builder()
                .id("job-001")
                .companyId("comp-001")
                .title("Staff Software Engineer")
                .description("Build high-throughput event sourcing pipelines")
                .requiredSkills(List.of("java", "kafka", "k8s"))
                .location("Remote")
                .jobType("FULL_TIME")
                .status("ACTIVE")
                .createdAt(Instant.now())
                .build();

        when(searchService.searchJobs(eq("engineer"), eq("Remote"), eq("java"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(job), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/search/jobs")
                        .param("q", "engineer")
                        .param("location", "Remote")
                        .param("skill", "java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Staff Software Engineer"))
                .andExpect(jsonPath("$.content[0].status").value("ACTIVE"));
    }

    @Test
    @DisplayName("GET /api/search/candidates should return 200 with paginated candidates")
    void testSearchCandidates() throws Exception {
        CandidateDocument candidate = CandidateDocument.builder()
                .id("cand-001")
                .userId("user-001")
                .firstName("Sarah")
                .lastName("Connor")
                .headline("Principal Architect")
                .summary("10+ years designing enterprise distributed platforms")
                .skills(List.of("java", "spring", "docker"))
                .experienceYears(10)
                .build();

        when(searchService.searchCandidates(eq("architect"), eq("java"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(candidate), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/search/candidates")
                        .header("X-User-Role", "RECRUITER")
                        .param("q", "architect")
                        .param("skill", "java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].firstName").value("Sarah"))
                .andExpect(jsonPath("$.content[0].headline").value("Principal Architect"));
    }

    @Test
    @DisplayName("GET /api/search/candidates should return 403 Forbidden for CANDIDATE role")
    void testSearchCandidatesForbiddenForCandidate() throws Exception {
        mockMvc.perform(get("/api/search/candidates")
                        .header("X-User-Role", "CANDIDATE")
                        .param("q", "architect"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(searchService, never()).searchCandidates(any(), any(), any());
    }

    @Test
    @DisplayName("POST /api/search/jobs/index should manually index a job document")
    void testIndexJobManual() throws Exception {
        JobDocument job = JobDocument.builder()
                .id("manual-job-1")
                .title("DevOps Engineer")
                .build();

        doNothing().when(searchService).indexJob(any(JobDocument.class));

        mockMvc.perform(post("/api/search/jobs/index")
                        .header("X-User-Role", "RECRUITER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(job)))
                .andExpect(status().isOk());

        verify(searchService, times(1)).indexJob(any(JobDocument.class));
    }

    @Test
    @DisplayName("POST /api/search/candidates/index should manually index a candidate document")
    void testIndexCandidateManual() throws Exception {
        CandidateDocument candidate = CandidateDocument.builder()
                .id("manual-cand-1")
                .firstName("John")
                .lastName("Doe")
                .build();

        doNothing().when(searchService).indexCandidate(any(CandidateDocument.class));

        mockMvc.perform(post("/api/search/candidates/index")
                        .header("X-User-Role", "RECRUITER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(candidate)))
                .andExpect(status().isOk());

        verify(searchService, times(1)).indexCandidate(any(CandidateDocument.class));
    }

    @Test
    @DisplayName("Hardening: Reject search query > 200 chars and clamp oversized page size to 100")
    void testSearchHardeningGuards() throws Exception {
        String longQuery = "x".repeat(201);
        mockMvc.perform(get("/api/search/jobs").param("q", longQuery))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        when(searchService.searchJobs(eq("java"), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 100), 0));

        mockMvc.perform(get("/api/search/jobs?q=java&size=5000&page=999"))
                .andExpect(status().isOk());

        org.mockito.ArgumentCaptor<Pageable> captor = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(searchService).searchJobs(eq("java"), any(), any(), captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(100, captor.getValue().getPageSize());
        org.junit.jupiter.api.Assertions.assertEquals(99, captor.getValue().getPageNumber());
    }
}
