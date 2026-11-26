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
    }
}
