package com.smarthire.ai.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.ai.dto.MatchResult;
import com.smarthire.ai.service.MatchingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ApplicationCreatedKafkaConsumerTest {

    @Mock
    private MatchingService matchingService;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private ApplicationCreatedKafkaConsumer consumer;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(consumer, "aiMatchCompletedTopic", "ai.match.completed");
    }

    @Test
    @DisplayName("Should evaluate candidate fit on application.created and emit ai.match.completed event")
    void testOnApplicationCreatedEmitsMatchCompleted() {
        String appId = UUID.randomUUID().toString();
        String candId = UUID.randomUUID().toString();
        String jobId = UUID.randomUUID().toString();

        String eventJson = """
                {
                    "applicationId": "%s",
                    "candidateId": "%s",
                    "jobId": "%s",
                    "candidateSummary": "6 years Java Kafka engineer",
                    "candidateSkills": ["Java", "Kafka", "Spring Boot"],
                    "candidateExpYears": 6,
                    "jobTitle": "Senior Backend Engineer",
                    "requiredSkills": ["Java", "Kafka"]
                }
                """.formatted(appId, candId, jobId);

        when(matchingService.evaluateMatch(anyString(), anyList(), anyInt(), anyString(), anyString(), anyList()))
                .thenReturn(new MatchResult(candId, 88, "Strong Kafka & Java fit", List.of("Java", "Kafka"), List.of(), "STRONG_MATCH"));
        when(kafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn(java.util.concurrent.CompletableFuture.failedFuture(new RuntimeException("kafka timeout")));

        consumer.onApplicationCreated(eventJson);

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate, times(1)).send(eq("ai.match.completed"), eq(appId), payloadCaptor.capture());

        String payload = payloadCaptor.getValue();
        assertTrue(payload.contains(appId));
        assertTrue(payload.contains("\"score\":88"));
        assertTrue(payload.contains("STRONG_MATCH"));
    }

    @Test
    @DisplayName("Should handle malformed JSON gracefully")
    void testOnApplicationCreatedMalformedJson() {
        assertDoesNotThrow(() -> consumer.onApplicationCreated("{ broken"));
        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
    }
}
