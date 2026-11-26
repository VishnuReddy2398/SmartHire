package com.smarthire.search.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.search.document.JobDocument;
import com.smarthire.search.service.SearchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobEventIndexerConsumerTest {

    @Mock
    private SearchService searchService;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private JobEventIndexerConsumer consumer;

    @Test
    @DisplayName("Should parse job.published Kafka event and index into Elasticsearch")
    void testOnJobPublishedSuccess() {
        String eventJson = """
                {
                    "id": "job-kafka-123",
                    "companyId": "comp-789",
                    "title": "Senior Distributed Systems Engineer",
                    "description": "Expert in Kafka, Spring Boot and Kubernetes",
                    "requiredSkills": ["Java", "Kafka", "PostgreSQL"],
                    "location": "Berlin",
                    "jobType": "FULL_TIME",
                    "experienceMinYears": 5,
                    "experienceMaxYears": 10,
                    "salaryMin": 90000.0,
                    "salaryMax": 130000.0
                }
                """;

        consumer.onJobPublished(eventJson);

        ArgumentCaptor<JobDocument> captor = ArgumentCaptor.forClass(JobDocument.class);
        verify(searchService, times(1)).indexJob(captor.capture());

        JobDocument doc = captor.getValue();
        assertEquals("job-kafka-123", doc.getId());
        assertEquals("comp-789", doc.getCompanyId());
        assertEquals("Senior Distributed Systems Engineer", doc.getTitle());
        assertEquals("ACTIVE", doc.getStatus());
        assertEquals("Berlin", doc.getLocation());
        assertTrue(doc.getRequiredSkills().contains("java"));
        assertTrue(doc.getRequiredSkills().contains("kafka"));
    }

    @Test
    @DisplayName("Should handle malformed JSON in job.published gracefully without crashing")
    void testOnJobPublishedMalformedJson() {
        String malformedJson = "{ invalid-json ";

        assertDoesNotThrow(() -> consumer.onJobPublished(malformedJson));
        verify(searchService, never()).indexJob(any());
    }

    @Test
    @DisplayName("Should parse job.closed Kafka event and remove document from search index")
    void testOnJobClosedSuccess() {
        String eventJson = """
                {
                    "jobId": "job-kafka-123",
                    "status": "CLOSED"
                }
                """;

        consumer.onJobClosed(eventJson);

        verify(searchService, times(1)).removeJob("job-kafka-123");
    }

    @Test
    @DisplayName("Should handle malformed JSON in job.closed gracefully without throwing")
    void testOnJobClosedMalformedJson() {
        String malformedJson = "{ unclosed-bracket: true ";

        assertDoesNotThrow(() -> consumer.onJobClosed(malformedJson));
        verify(searchService, never()).removeJob(any());
    }

    @Test
    @DisplayName("Hardening: Ignore job.published payload missing an id instead of NPE poison-pill")
    void testOnJobPublishedMissingId() {
        assertDoesNotThrow(() -> consumer.onJobPublished("{\"title\":\"Orphan\"}"));
        verify(searchService, never()).indexJob(any());
    }
}
