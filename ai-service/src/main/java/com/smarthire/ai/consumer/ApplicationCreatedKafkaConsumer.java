package com.smarthire.ai.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.ai.dto.MatchResult;
import com.smarthire.ai.service.MatchingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class ApplicationCreatedKafkaConsumer {

    private final MatchingService matchingService;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @Value("${kafka.topics.ai-match-completed:ai.match.completed}")
    private String aiMatchCompletedTopic;

    @KafkaListener(topics = "${kafka.topics.application-created:application.created}", groupId = "ai-service-group")
    public void onApplicationCreated(String message) {
        log.info("AI Service received application.created event: {}", message);
        try {
            JsonNode root = objectMapper.readTree(message);
            if (!root.has("applicationId")) {
                return;
            }

            String applicationId = root.get("applicationId").asText();
            String candidateId = root.has("candidateId") ? root.get("candidateId").asText() : "";
            String jobId = root.has("jobId") ? root.get("jobId").asText() : "";

            String candidateSummary = root.has("candidateSummary")
                    ? root.get("candidateSummary").asText()
                    : "Backend Software Engineer applying for job " + jobId;
            List<String> candidateSkills = extractStringList(root, "candidateSkills", List.of("Java", "Spring Boot", "SQL"));
            int candidateExpYears = root.has("candidateExpYears") ? root.get("candidateExpYears").asInt(4) : 4;

            String jobTitle = root.has("jobTitle") ? root.get("jobTitle").asText() : "Software Engineer";
            String jobDescription = root.has("jobDescription") ? root.get("jobDescription").asText() : "Enterprise backend services";
            List<String> requiredSkills = extractStringList(root, "requiredSkills", List.of("Java", "Spring Boot"));

            MatchResult result = matchingService.evaluateMatch(
                    candidateSummary, candidateSkills, candidateExpYears,
                    jobTitle, jobDescription, requiredSkills
            );

            Map<String, Object> payload = Map.of(
                    "messageId", UUID.randomUUID().toString(),
                    "applicationId", applicationId,
                    "candidateId", candidateId,
                    "jobId", jobId,
                    "score", result.score(),
                    "reason", result.reasoning(),
                    "recommendation", result.recommendation()
            );

            String json = objectMapper.writeValueAsString(payload);
            var future = kafkaTemplate.send(aiMatchCompletedTopic, applicationId, json);
            if (future != null) {
                future.whenComplete((res, ex) -> {
                    if (ex != null) {
                        log.error("Async Kafka send failed for ai.match.completed applicationId={}: {}", applicationId, ex.getMessage());
                    }
                });
            }
            log.info("Emitted ai.match.completed for applicationId={}, score={}", applicationId, result.score());

        } catch (Exception e) {
            log.error("Failed to evaluate AI match for application.created: {}", e.getMessage(), e);
        }
    }

    private List<String> extractStringList(JsonNode root, String field, List<String> fallback) {
        if (root.has(field) && root.get(field).isArray()) {
            List<String> list = new ArrayList<>();
            root.get(field).forEach(n -> list.add(n.asText()));
            if (!list.isEmpty()) {
                return list;
            }
        }
        return fallback;
    }
}
