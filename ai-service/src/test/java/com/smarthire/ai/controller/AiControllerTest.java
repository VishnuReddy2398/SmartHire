package com.smarthire.ai.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.ai.agent.RecruiterAgent;
import com.smarthire.ai.dto.*;
import com.smarthire.ai.service.JdEnrichmentService;
import com.smarthire.ai.service.MatchingService;
import com.smarthire.ai.service.ResumeParserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AiControllerTest {

    private MockMvc mockMvc;

    @Mock
    private ResumeParserService resumeParserService;

    @Mock
    private JdEnrichmentService jdEnrichmentService;

    @Mock
    private MatchingService matchingService;

    @Mock
    private RecruiterAgent recruiterAgent;

    @InjectMocks
    private AiController aiController;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(aiController)
                .setControllerAdvice(new com.smarthire.ai.exception.GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/ai/parse-resume should accept multipart resume and return structured candidate DTO")
    void testParseResume() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "resume.pdf", "application/pdf", "sample pdf content".getBytes());

        ResumeParseResult mockResult = new ResumeParseResult(
                "John Doe", "john@example.com", "+1234567890",
                "Senior Cloud Engineer",
                "Specialized in event-driven AWS cloud architectures",
                List.of("Java", "Kafka", "AWS"),
                7,
                List.of("B.S. in Computer Science"),
                List.of("AWS Solutions Architect")
        );

        when(resumeParserService.parseResume(any())).thenReturn(mockResult);

        mockMvc.perform(multipart("/api/ai/parse-resume").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("John Doe"))
                .andExpect(jsonPath("$.headline").value("Senior Cloud Engineer"))
                .andExpect(jsonPath("$.experienceYears").value(7));

        verify(resumeParserService, times(1)).parseResume(any());
    }

    @Test
    @DisplayName("POST /api/ai/enrich-jd should enrich raw job description with skills and seniority")
    void testEnrichJobDescription() throws Exception {
        JdEnrichResult result = new JdEnrichResult(
                List.of("Java", "Spring Boot", "Kafka"),
                List.of("Elasticsearch", "Docker"),
                "SENIOR",
                List.of("Java 17", "PostgreSQL", "Kafka"),
                "Fintech",
                true
        );

        when(jdEnrichmentService.enrichJobDescription(eq("Senior Backend Engineer"), anyString()))
                .thenReturn(result);

        mockMvc.perform(post("/api/ai/enrich-jd")
                        .header("X-User-Role", "RECRUITER")
                        .param("title", "Senior Backend Engineer")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("We are seeking an engineer with 5+ years Java and Kafka experience"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seniorityLevel").value("SENIOR"))
                .andExpect(jsonPath("$.requiredSkills[0]").value("Java"))
                .andExpect(jsonPath("$.remoteFriendly").value(true));

        verify(jdEnrichmentService, times(1)).enrichJobDescription(eq("Senior Backend Engineer"), anyString());
    }

    @Test
    @DisplayName("POST /api/ai/match should score candidate fit against job requirements")
    void testEvaluateMatch() throws Exception {
        MatchResult result = new MatchResult(
                "cand-001",
                85,
                "Strong candidate with hands-on Kafka and Java experience matching job requirements",
                List.of("Java", "Kafka"),
                List.of("Kubernetes"),
                "STRONG_MATCH"
        );

        when(matchingService.evaluateMatch(
                anyString(), anyList(), anyInt(), anyString(), anyString(), anyList()))
                .thenReturn(result);

        mockMvc.perform(post("/api/ai/match")
                        .header("X-User-Role", "RECRUITER")
                        .param("candidateSummary", "Senior backend developer")
                        .param("candidateSkills", "Java", "Kafka")
                        .param("candidateExpYears", "6")
                        .param("jobTitle", "Java Kafka Architect")
                        .param("jobDescription", "Build streaming pipelines")
                        .param("requiredSkills", "Java", "Kafka", "Kubernetes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(85))
                .andExpect(jsonPath("$.matchedSkills[0]").value("Java"))
                .andExpect(jsonPath("$.recommendation").value("STRONG_MATCH"));

        verify(matchingService, times(1)).evaluateMatch(
                anyString(), anyList(), anyInt(), anyString(), anyString(), anyList());
    }

    @Test
    @DisplayName("POST /api/ai/chat should route recruiter natural language query to ReAct agent")
    void testChatWithRecruiterAgent() throws Exception {
        ChatRequest request = new ChatRequest("conv-123", "Shortlist candidate 1", "job-456");
        ChatResponse response = new ChatResponse(
                "conv-123",
                "Candidate has been successfully moved to SHORTLISTED stage.",
                List.of("advanceApplicationStage"),
                List.of()
        );

        when(recruiterAgent.handleChat(any(ChatRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/ai/chat")
                        .header("X-User-Role", "RECRUITER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value("conv-123"))
                .andExpect(jsonPath("$.reply").value("Candidate has been successfully moved to SHORTLISTED stage."))
                .andExpect(jsonPath("$.toolsInvoked[0]").value("advanceApplicationStage"));

        verify(recruiterAgent, times(1)).handleChat(any(ChatRequest.class));
    }

    @Test
    @DisplayName("POST /api/ai/chat should return 403 Forbidden for CANDIDATE role")
    void testChatForbiddenForCandidate() throws Exception {
        ChatRequest request = new ChatRequest("conv-999", "Show private candidates", "job-1");

        mockMvc.perform(post("/api/ai/chat")
                        .header("X-User-Role", "CANDIDATE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(recruiterAgent, never()).handleChat(any());
    }

    @Test
    @DisplayName("Hardening: Reject oversized chat query (>1000 chars), blank title, and empty resume file")
    void testInputValidationHardening() throws Exception {
        ChatRequest oversizedChat = new ChatRequest("c1", "q".repeat(1001), null);
        mockMvc.perform(post("/api/ai/chat")
                        .header("X-User-Role", "RECRUITER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(oversizedChat)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/ai/enrich-jd")
                        .header("X-User-Role", "RECRUITER")
                        .param("title", "   ")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("Valid description"))
                .andExpect(status().isBadRequest());

        MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);
        mockMvc.perform(multipart("/api/ai/parse-resume").file(emptyFile))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/ai/match")
                        .header("X-User-Role", "RECRUITER")
                        .param("candidateSummary", "Dev")
                        .param("candidateSkills", "Java")
                        .param("candidateExpYears", "-5")
                        .param("jobTitle", "Engineer")
                        .param("jobDescription", "Backend")
                        .param("requiredSkills", "Java"))
                .andExpect(status().isBadRequest());

        // Verify RestClientCustomizer bean configures bounded HTTP client factory cleanly
        org.springframework.web.client.RestClient.Builder builder = org.springframework.web.client.RestClient.builder();
        new com.smarthire.ai.config.AiConfig().aiRestClientTimeoutCustomizer().customize(builder);
        org.junit.jupiter.api.Assertions.assertNotNull(builder.build());
    }
}
