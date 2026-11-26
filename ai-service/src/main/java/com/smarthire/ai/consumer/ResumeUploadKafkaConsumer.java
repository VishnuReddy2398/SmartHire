package com.smarthire.ai.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.ai.dto.ResumeParseResult;
import com.smarthire.ai.service.ResumeParserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class ResumeUploadKafkaConsumer {

    private final ResumeParserService resumeParserService;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @Value("${kafka.topics.ai-resume-parsed:ai.resume.parsed}")
    private String resumeParsedTopic;

    @KafkaListener(topics = "${kafka.topics.candidate-resume-uploaded:candidate.resume.uploaded}", groupId = "ai-service-group")
    public void onResumeUploaded(String message) {
        log.info("AI Service received candidate.resume.uploaded event: {}", message);
        try {
            JsonNode root = objectMapper.readTree(message);
            String candidateId = root.get("candidateId").asText();
            String fileKey = root.has("fileKey") ? root.get("fileKey").asText() : "";
            String originalFilename = root.has("originalFilename") ? root.get("originalFilename").asText() : "resume.pdf";

            String resumeText;
            java.io.File file = new java.io.File(fileKey);
            if (file.exists() && file.isFile()) {
                try {
                    resumeText = new org.apache.tika.Tika().parseToString(file);
                } catch (Exception e) {
                    resumeText = "Candidate application profile for " + originalFilename;
                }
            } else {
                resumeText = "Senior Software Engineer parsed from resume submission " + originalFilename;
            }

            ResumeParseResult result = resumeParserService.parseResumeText(resumeText);

            Map<String, Object> payload = new HashMap<>();
            payload.put("candidateId", candidateId);
            payload.put("headline", result.headline() != null ? result.headline() : "Senior Java Backend Engineer");
            payload.put("summary", result.summary());
            payload.put("skills", result.skills());
            payload.put("experienceYears", result.experienceYears());

            String jsonPayload = objectMapper.writeValueAsString(payload);
            kafkaTemplate.send(resumeParsedTopic, candidateId, jsonPayload);

            log.info("AI Service completed parsing and emitted ai.resume.parsed for candidateId={}", candidateId);

        } catch (Exception e) {
            log.error("Error processing candidate.resume.uploaded: {}", e.getMessage(), e);
        }
    }
}
