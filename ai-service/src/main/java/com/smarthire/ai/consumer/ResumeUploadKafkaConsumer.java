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

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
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

    @Value("${smarthire.storage.upload-dir:${java.io.tmpdir}/smarthire-uploads}")
    private String uploadDir;

    @KafkaListener(topics = "${kafka.topics.candidate-resume-uploaded:candidate.resume.uploaded}", groupId = "ai-service-group")
    public void onResumeUploaded(String message) {
        log.info("AI Service received candidate.resume.uploaded event: {}", message);
        try {
            JsonNode root = objectMapper.readTree(message);
            String candidateId = root.path("candidateId").asText("");
            if (candidateId.isBlank()) {
                return;
            }
            String fileKey = root.path("fileKey").asText("");
            String originalFilename = root.path("originalFilename").asText("resume.pdf");

            String resumeText = resolveAndExtractText(fileKey, originalFilename);
            ResumeParseResult result = resumeParserService.parseResumeText(resumeText);

            Map<String, Object> payload = new HashMap<>();
            payload.put("candidateId", candidateId);
            payload.put("headline", result.headline() != null ? result.headline() : "Senior Java Backend Engineer");
            payload.put("summary", result.summary());
            payload.put("skills", result.skills());
            payload.put("experienceYears", result.experienceYears());

            String jsonPayload = objectMapper.writeValueAsString(payload);
            var future = kafkaTemplate.send(resumeParsedTopic, candidateId, jsonPayload);
            if (future != null) {
                future.whenComplete((res, ex) -> {
                    if (ex != null) {
                        log.error("Async Kafka send failed for ai.resume.parsed candidateId={}: {}", candidateId, ex.getMessage());
                    }
                });
            }

            log.info("AI Service completed parsing and emitted ai.resume.parsed for candidateId={}", candidateId);

        } catch (Exception e) {
            log.error("Error processing candidate.resume.uploaded: {}", e.getMessage(), e);
        }
    }

    private String resolveAndExtractText(String fileKey, String originalFilename) {
        if (fileKey == null || fileKey.isBlank()) {
            return "Candidate application profile for " + originalFilename;
        }
        // Confine all resume reads inside the configured shared upload root to prevent Kafka payload path-traversal attacks.
        String baseRoot = (uploadDir != null && !uploadDir.isBlank())
                ? uploadDir
                : System.getProperty("java.io.tmpdir") + "/smarthire-uploads";
        Path baseDir = Paths.get(baseRoot).toAbsolutePath().normalize();
        Path resolvedPath = baseDir.resolve(fileKey).normalize();
        if (!resolvedPath.startsWith(baseDir)) {
            log.warn("Blocked path traversal attempt in resume fileKey: {}", fileKey);
            return "Candidate application profile for " + originalFilename;
        }

        File resumeFile = resolvedPath.toFile();
        if (resumeFile.exists() && resumeFile.isFile()) {
            try {
                String extracted = resumeParserService.extractTextFromFile(resumeFile);
                if (extracted != null && !extracted.isBlank()) {
                    return extracted;
                }
            } catch (Exception e) {
                log.warn("Failed reading resume file {}: {}", resumeFile, e.getMessage());
            }
        }
        return "Candidate application profile for " + originalFilename;
    }
}
