package com.smarthire.ai.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.ai.dto.ResumeParseResult;
import com.smarthire.ai.service.ResumeParserService;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ResumeUploadKafkaConsumerTest {

    @Mock
    private ResumeParserService resumeParserService;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private ResumeUploadKafkaConsumer consumer;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(consumer, "resumeParsedTopic", "ai.resume.parsed");
    }

    @Test
    @DisplayName("Should consume candidate.resume.uploaded, parse resume, and emit ai.resume.parsed event")
    void testOnResumeUploadedSuccess() {
        String eventJson = """
                {
                    "candidateId": "cand-uuid-123",
                    "fileKey": "non-existent-temp-file.pdf",
                    "originalFilename": "alex_resume.pdf"
                }
                """;

        ResumeParseResult mockParsed = new ResumeParseResult(
                "Alex Doe",
                "alex@example.com",
                "+1234567890",
                "Senior Distributed Systems Engineer",
                "Expert in building fault-tolerant microservices",
                List.of("Java", "Kafka", "Kubernetes", "PostgreSQL"),
                8,
                List.of("M.S. in Computer Science"),
                List.of("CKA Certified")
        );

        when(resumeParserService.parseResumeText(anyString())).thenReturn(mockParsed);

        consumer.onResumeUploaded(eventJson);

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate, times(1)).send(
                eq("ai.resume.parsed"),
                eq("cand-uuid-123"),
                payloadCaptor.capture()
        );

        String sentPayload = payloadCaptor.getValue();
        assertTrue(sentPayload.contains("cand-uuid-123"));
        assertTrue(sentPayload.contains("Senior Distributed Systems Engineer"));
        assertTrue(sentPayload.contains("Java"));
    }

    @Test
    @DisplayName("Should handle malformed JSON gracefully without crashing Kafka consumer")
    void testOnResumeUploadedMalformedJson() {
        String malformedJson = "{ invalid-json-payload-broken ";

        assertDoesNotThrow(() -> consumer.onResumeUploaded(malformedJson));
        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Should resolve and extract text from real resume file on shared storage")
    void testOnResumeUploadedReadsRealFileOnDisk() throws Exception {
        java.nio.file.Path tempDir = java.nio.file.Files.createTempDirectory("smarthire-test-uploads");
        java.nio.file.Path resumeFile = tempDir.resolve("real_cv.txt");
        java.nio.file.Files.writeString(resumeFile, "Senior Distributed Java Engineer");
        ReflectionTestUtils.setField(consumer, "uploadDir", tempDir.toString());

        when(resumeParserService.extractTextFromFile(any())).thenReturn("Senior Distributed Java Engineer");
        when(resumeParserService.parseResumeText("Senior Distributed Java Engineer")).thenReturn(new ResumeParseResult(
                "Alex", null, null, "Senior Engineer", "Summary", List.of("Java"), 6, List.of(), List.of()
        ));

        String json = """
                {
                  "candidateId": "cand-real-file",
                  "fileKey": "real_cv.txt",
                  "originalFilename": "real_cv.txt"
                }
                """;
        consumer.onResumeUploaded(json);

        verify(resumeParserService, times(1)).extractTextFromFile(any());
        verify(kafkaTemplate, times(1)).send(eq("ai.resume.parsed"), eq("cand-real-file"), anyString());
        java.nio.file.Files.deleteIfExists(resumeFile);
        java.nio.file.Files.deleteIfExists(tempDir);
    }

    @Test
    @DisplayName("Hardening: Block path-traversal fileKey from reading outside shared upload directory")
    void testOnResumeUploadedBlocksPathTraversal() throws Exception {
        java.nio.file.Path tempDir = java.nio.file.Files.createTempDirectory("smarthire-safe-root");
        ReflectionTestUtils.setField(consumer, "uploadDir", tempDir.toString());
        when(resumeParserService.parseResumeText("Candidate application profile for secret.pdf"))
                .thenReturn(new ResumeParseResult("C", null, null, "Eng", "Sum", List.of("Java"), 2, List.of(), List.of()));

        consumer.onResumeUploaded("""
                {
                  "candidateId": "cand-sec-1",
                  "fileKey": "../../../../etc/passwd",
                  "originalFilename": "secret.pdf"
                }
                """);

        verify(resumeParserService, never()).extractTextFromFile(any());
        verify(kafkaTemplate, times(1)).send(eq("ai.resume.parsed"), eq("cand-sec-1"), anyString());
        java.nio.file.Files.deleteIfExists(tempDir);
    }
}
