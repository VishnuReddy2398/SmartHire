package com.smarthire.ai.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.ai.dto.MatchResult;
import com.smarthire.ai.service.MatchingService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class ApplicationCreatedKafkaConsumer {

    private final MatchingService matchingService;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    @Value("${kafka.topics.ai-match-completed:ai.match.completed}")
    private String aiMatchCompletedTopic;

    @Value("${smarthire.services.job-url:http://localhost:8082}")
    private String jobServiceUrl;

    @Value("${smarthire.services.candidate-url:http://localhost:8083}")
    private String candidateServiceUrl;

    public ApplicationCreatedKafkaConsumer(
            MatchingService matchingService,
            KafkaTemplate<String, String> kafkaTemplate,
            ObjectMapper objectMapper) {
        this(matchingService, kafkaTemplate, objectMapper, buildBoundedRestClient());
    }

    @Autowired
    ApplicationCreatedKafkaConsumer(
            MatchingService matchingService,
            KafkaTemplate<String, String> kafkaTemplate,
            ObjectMapper objectMapper,
            @Autowired(required = false) RestClient restClient) {
        this.matchingService = matchingService;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.restClient = restClient != null ? restClient : buildBoundedRestClient();
    }

    private static RestClient buildBoundedRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        return RestClient.builder().requestFactory(factory).build();
    }

    @KafkaListener(topics = "${kafka.topics.application-created:application.created}", groupId = "ai-service-group")
    public void onApplicationCreated(String message) {
        log.info("AI Service received application.created event: {}", message);
        try {
            JsonNode root = objectMapper.readTree(message);
            if (!root.has("applicationId") || root.path("applicationId").asText("").isBlank()) {
                return;
            }

            String applicationId = root.get("applicationId").asText();
            String candidateId = root.path("candidateId").asText("");
            String jobId = root.path("jobId").asText("");

            String candidateSummary = root.has("candidateSummary") ? root.get("candidateSummary").asText("") : "";
            List<String> candidateSkills = extractStringList(root, "candidateSkills", List.of());
            int candidateExpYears = root.path("candidateExpYears").asInt(0);

            String jobTitle = root.has("jobTitle") ? root.get("jobTitle").asText("") : "";
            String jobDescription = root.has("jobDescription") ? root.get("jobDescription").asText("") : "";
            List<String> requiredSkills = extractStringList(root, "requiredSkills", List.of());

            // Hydrate missing job/candidate context from downstream services instead of scoring against static mock Java defaults.
            if (requiredSkills.isEmpty() && !jobId.isBlank() && jobServiceUrl != null) {
                JsonNode jobNode = fetchJsonQuietly(jobServiceUrl + "/api/jobs/" + jobId, null);
                if (jobNode != null) {
                    if (jobTitle.isBlank()) jobTitle = jobNode.path("title").asText("");
                    if (jobDescription.isBlank()) jobDescription = jobNode.path("description").asText("");
                    requiredSkills = extractStringList(jobNode, "requiredSkills", requiredSkills);
                }
            }
            if (candidateSkills.isEmpty() && !candidateId.isBlank() && candidateServiceUrl != null) {
                JsonNode candNode = fetchJsonQuietly(candidateServiceUrl + "/api/candidates/by-user/" + candidateId, candidateId);
                if (candNode != null) {
                    if (candidateSummary.isBlank()) candidateSummary = candNode.path("summary").asText(candNode.path("headline").asText(""));
                    if (candidateExpYears == 0) candidateExpYears = Math.max(0, candNode.path("experienceYears").asInt(0));
                    candidateSkills = extractStringList(candNode, "skills", candidateSkills);
                }
            }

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

    private JsonNode fetchJsonQuietly(String url, String userIdHeader) {
        try {
            RestClient.RequestHeadersSpec<?> req = restClient.get().uri(url).header("X-User-Role", "RECRUITER");
            if (userIdHeader != null && !userIdHeader.isBlank()) {
                req = req.header("X-User-Id", userIdHeader);
            }
            String body = req.retrieve().body(String.class);
            return (body != null && !body.isBlank()) ? objectMapper.readTree(body) : null;
        } catch (Exception e) {
            log.debug("Context hydration lookup skipped/failed for {}: {}", url, e.getMessage());
            return null;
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
