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

    @Test
    @DisplayName("CR-010: Hydrate missing job and candidate context over bounded RestClient before scoring")
    void testOnApplicationCreatedHydratesViaRestClient() {
        org.springframework.web.client.RestClient.Builder builder = org.springframework.web.client.RestClient.builder();
        org.springframework.test.web.client.MockRestServiceServer server =
                org.springframework.test.web.client.MockRestServiceServer.bindTo(builder).build();
        ApplicationCreatedKafkaConsumer hydratingConsumer = new ApplicationCreatedKafkaConsumer(
                matchingService, kafkaTemplate, objectMapper, builder.build());
        ReflectionTestUtils.setField(hydratingConsumer, "aiMatchCompletedTopic", "ai.match.completed");
        ReflectionTestUtils.setField(hydratingConsumer, "jobServiceUrl", "http://job-service:8082");
        ReflectionTestUtils.setField(hydratingConsumer, "candidateServiceUrl", "http://candidate-service:8083");

        String appId = UUID.randomUUID().toString();
        String candId = UUID.randomUUID().toString();
        String jobId = UUID.randomUUID().toString();

        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo("http://job-service:8082/api/jobs/" + jobId))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                        "{\"title\":\"Principal Java Dev\",\"description\":\"Distributed Kafka\",\"requiredSkills\":[\"Java\",\"Kafka\"]}",
                        org.springframework.http.MediaType.APPLICATION_JSON));
        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo("http://candidate-service:8083/api/candidates/by-user/" + candId))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                        "{\"summary\":\"8y microservices\",\"experienceYears\":8,\"skills\":[\"Java\",\"Kafka\"]}",
                        org.springframework.http.MediaType.APPLICATION_JSON));

        when(matchingService.evaluateMatch(eq("8y microservices"), eq(List.of("Java", "Kafka")), eq(8),
                eq("Principal Java Dev"), eq("Distributed Kafka"), eq(List.of("Java", "Kafka"))))
                .thenReturn(new MatchResult(candId, 92, "Real hydrated fit", List.of("Java", "Kafka"), List.of(), "STRONG_MATCH"));

        hydratingConsumer.onApplicationCreated("""
                {"applicationId":"%s","candidateId":"%s","jobId":"%s"}
                """.formatted(appId, candId, jobId));

        server.verify();
        verify(kafkaTemplate, times(1)).send(eq("ai.match.completed"), eq(appId), contains("\"score\":92"));
    }
}
