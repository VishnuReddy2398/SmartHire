package com.smarthire.ai.service;

import com.smarthire.ai.dto.JdEnrichResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class JdEnrichmentServiceTest {

    @Mock
    private ChatClient chatClient;

    @InjectMocks
    private JdEnrichmentService jdEnrichmentService;

    @Test
    @DisplayName("Should extract technical requirements, nice-to-haves and seniority from raw description")
    void testEnrichJobDescription() {
        String title = "Lead Software Engineer";
        String description = "We need a leader to drive our event-driven architecture using Kafka, Spring Cloud, and Java 17.";

        JdEnrichResult result = jdEnrichmentService.enrichJobDescription(title, description);

        assertNotNull(result);
        assertNotNull(result.requiredSkills());
        assertFalse(result.requiredSkills().isEmpty());
        assertTrue(result.requiredSkills().contains("Java") || result.requiredSkills().contains("Kafka"));
        assertNotNull(result.seniorityLevel());
    }
}
