package com.smarthire.search.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.search.document.JobDocument;
import com.smarthire.search.service.SearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class JobEventIndexerConsumer {

    private final SearchService searchService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "${kafka.topics.job-published:job.published}", groupId = "search-service-group")
    public void onJobPublished(String message) {
        log.info("Search service consumed job.published event: {}", message);
        try {
            JsonNode root = objectMapper.readTree(message);
            // Ignore malformed or partial lifecycle events missing an id instead of creating orphan poison-pill loops.
            String jobId = root.path("id").asText("");
            if (jobId.isBlank()) {
                return;
            }
            List<String> requiredSkills = new ArrayList<>();
            if (root.has("requiredSkills") && root.get("requiredSkills").isArray()) {
                root.get("requiredSkills").forEach(s -> requiredSkills.add(s.asText().toLowerCase()));
            }

            JobDocument doc = JobDocument.builder()
                    .id(jobId)
                    .companyId(root.path("companyId").asText(""))
                    .title(root.path("title").asText(""))
                    .description(root.path("description").asText(""))
                    .requiredSkills(requiredSkills)
                    .location(root.path("location").asText(""))
                    .jobType(root.path("jobType").asText(""))
                    .experienceMinYears(root.has("experienceMinYears") && !root.get("experienceMinYears").isNull() ? root.get("experienceMinYears").asInt() : null)
                    .experienceMaxYears(root.has("experienceMaxYears") && !root.get("experienceMaxYears").isNull() ? root.get("experienceMaxYears").asInt() : null)
                    .salaryMin(root.has("salaryMin") && !root.get("salaryMin").isNull() ? root.get("salaryMin").asDouble() : null)
                    .salaryMax(root.has("salaryMax") && !root.get("salaryMax").isNull() ? root.get("salaryMax").asDouble() : null)
                    .status("ACTIVE")
                    .createdAt(Instant.now())
                    .build();

            searchService.indexJob(doc);
        } catch (Exception e) {
            log.error("Failed to index job from published event: {}", e.getMessage(), e);
        }
    }

    @KafkaListener(topics = "${kafka.topics.job-closed:job.closed}", groupId = "search-service-group")
    public void onJobClosed(String message) {
        log.info("Search service consumed job.closed event: {}", message);
        try {
            JsonNode root = objectMapper.readTree(message);
            if (root.has("jobId")) {
                searchService.removeJob(root.get("jobId").asText());
            }
        } catch (Exception e) {
            log.error("Failed to remove closed job from search index: {}", e.getMessage());
        }
    }
}
