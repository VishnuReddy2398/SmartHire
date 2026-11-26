package com.smarthire.search.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.search.document.CandidateDocument;
import com.smarthire.search.service.SearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class CandidateEventIndexerConsumer {

    private final SearchService searchService;
    private final ObjectMapper objectMapper;

    // Keep CQRS candidate search index synchronized whenever profiles are created, edited, or AI-enriched.
    @KafkaListener(topics = "${kafka.topics.candidate-profile-updated:candidate.profile.updated}", groupId = "search-service-group")
    public void onCandidateProfileUpdated(String message) {
        try {
            JsonNode root = objectMapper.readTree(message);
            String candidateId = root.path("id").asText("");
            if (candidateId.isBlank()) {
                return;
            }
            List<String> skills = new ArrayList<>();
            if (root.has("skills") && root.get("skills").isArray()) {
                root.get("skills").forEach(s -> skills.add(s.asText().toLowerCase()));
            }
            CandidateDocument doc = CandidateDocument.builder()
                    .id(candidateId)
                    .userId(root.path("userId").asText(""))
                    .firstName(root.path("firstName").asText(""))
                    .lastName(root.path("lastName").asText(""))
                    .headline(root.path("headline").asText(""))
                    .summary(root.path("summary").asText(""))
                    .skills(skills)
                    .experienceYears(root.has("experienceYears") && !root.get("experienceYears").isNull()
                            ? root.get("experienceYears").asInt() : null)
                    .currentLocation(root.path("currentLocation").asText(""))
                    .openToRelocation(root.path("openToRelocation").asBoolean(true))
                    .profileVisibility(root.path("profileVisibility").asText("RECRUITER_ONLY"))
                    .build();
            searchService.indexCandidate(doc);
        } catch (Exception e) {
            log.error("Failed to index candidate.profile.updated event: {}", e.getMessage());
        }
    }
}
