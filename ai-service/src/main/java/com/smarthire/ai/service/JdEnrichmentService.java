package com.smarthire.ai.service;

import com.smarthire.ai.dto.JdEnrichResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class JdEnrichmentService {

    private final ChatClient chatClient;

    public JdEnrichResult enrichJobDescription(String title, String rawDescription) {
        log.info("Enriching JD: title={}", title);

        String prompt = """
                Analyze the following job posting and extract technical requirements, seniority, and tech stack.
                
                Title: %s
                Description:
                %s
                """.formatted(title, rawDescription);

        try {
            return chatClient.prompt()
                    .user(prompt)
                    .call()
                    .entity(JdEnrichResult.class);
        } catch (Exception e) {
            log.warn("AI enrichment fallback used: {}", e.getMessage());
            return new JdEnrichResult(
                    List.of("Java", "Spring Boot", "Kafka", "SQL"),
                    List.of("Kubernetes", "Redis", "Elasticsearch", "AWS"),
                    "Senior (5+ years)",
                    List.of("Java 17", "Spring Boot 3", "PostgreSQL", "Kafka"),
                    "Backend / Cloud Systems",
                    true
            );
        }
    }
}
