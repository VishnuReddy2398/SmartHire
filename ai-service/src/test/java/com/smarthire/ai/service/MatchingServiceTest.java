package com.smarthire.ai.service;

import com.smarthire.ai.dto.MatchResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MatchingServiceTest {

    @Mock
    private ChatClient chatClient;

    @InjectMocks
    private MatchingService matchingService;

    @Test
    @DisplayName("Should return valid MatchResult with score and architectural reasoning")
    void testEvaluateMatchFallback() {
        // When LLM mock triggers fallback or structured output
        MatchResult result = matchingService.evaluateMatch(
                "5.5 years Java Backend Engineer with Spring Boot and Kafka",
                List.of("Java", "Spring Boot", "Kafka", "PostgreSQL"),
                5,
                "Senior Java Engineer",
                "Looking for a Senior backend engineer with 5+ years building event-driven systems",
                List.of("Java", "Spring Boot", "Kafka")
        );

        assertNotNull(result);
        assertTrue(result.score() >= 70, "Qualified candidate should score >= 70");
        assertNotNull(result.reasoning());
        assertFalse(result.matchedSkills().isEmpty());
    }

    @Test
    @DisplayName("Should calculate lower score for candidate missing critical required skills")
    void testEvaluateMatchWithMissingSkills() {
        MatchResult result = matchingService.evaluateMatch(
                "Frontend junior developer specializing in CSS and HTML",
                List.of("HTML", "CSS", "Photoshop"),
                1,
                "Principal Cloud Infrastructure Architect",
                "10+ years designing Kubernetes clusters and multi-region Kafka",
                List.of("Kubernetes", "Kafka", "AWS", "Terraform", "Go")
        );

        assertNotNull(result);
        assertTrue(result.score() <= 50, "Unqualified candidate should score <= 50");
        assertEquals("LOW_MATCH", result.recommendation());
        assertFalse(result.missingSkills().isEmpty());
    }

    @Test
    @DisplayName("Resilience: Handle null skill lists cleanly without NPE and propagate real candidateId")
    void testEvaluateMatchNullSkillsSafe() {
        MatchResult result = matchingService.evaluateMatch(
                "cand-42", "Backend dev", null, -1, "Java Role", "Desc", null
        );
        assertEquals("cand-42", result.candidateId());
        assertNotNull(result.matchedSkills());
        assertNotNull(result.missingSkills());
    }

    @Test
    @DisplayName("AI Integration: Return structured LLM MatchResult directly when ChatClient succeeds")
    void testEvaluateMatchAiHappyPath() {
        var reqSpec = mock(ChatClient.ChatClientRequestSpec.class);
        var callSpec = mock(ChatClient.CallResponseSpec.class);
        MatchResult expected = new MatchResult("cand-9", 92, "AI score", List.of("Java"), List.of(), "STRONG_MATCH");

        when(chatClient.prompt()).thenReturn(reqSpec);
        when(reqSpec.user(anyString())).thenReturn(reqSpec);
        when(reqSpec.call()).thenReturn(callSpec);
        when(callSpec.entity(MatchResult.class)).thenReturn(expected);

        MatchResult actual = matchingService.evaluateMatch(
                "cand-9", "Summary", List.of("Java"), 6, "Senior", "Job desc", List.of("Java"));
        assertEquals(92, actual.score());
        assertEquals("STRONG_MATCH", actual.recommendation());
    }
}
