package com.smarthire.ai.service;

import com.smarthire.ai.dto.ResumeParseResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class ResumeParserServiceTest {

    @Mock
    private ChatClient chatClient;

    @InjectMocks
    private ResumeParserService resumeParserService;

    @Test
    @DisplayName("Should parse resume text and return structured candidate skills and experience")
    void testParseResumeTextFallback() {
        String sampleResumeText = """
                Alex Muller
                Email: alex.muller@example.de
                Phone: +49 176 1234567
                Senior Backend Engineer with 6 years experience in Java, Spring Boot,
                Apache Kafka, Microservices, and Elasticsearch.
                """;

        ResumeParseResult result = resumeParserService.parseResumeText(sampleResumeText);

        assertNotNull(result);
        assertNotNull(result.skills());
        assertTrue(result.skills().contains("Java"));
        assertTrue(result.skills().contains("Kafka"));
        assertTrue(result.experienceYears() >= 5);
    }

    @Test
    @DisplayName("Should parse resume file from MockMultipartFile via Apache Tika")
    void testParseResumeMultipartFile() {
        org.springframework.mock.web.MockMultipartFile file = new org.springframework.mock.web.MockMultipartFile(
                "file",
                "cv.txt",
                "text/plain",
                "Jane Doe. Senior Java Engineer with 7 years experience in Spring Boot and Kafka.".getBytes()
        );

        ResumeParseResult result = resumeParserService.parseResume(file);

        assertNotNull(result);
        assertNotNull(result.skills());
        assertTrue(result.skills().contains("Java"));
    }
}
