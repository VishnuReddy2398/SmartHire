package com.smarthire.search.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.search.document.CandidateDocument;
import com.smarthire.search.service.SearchService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CandidateEventIndexerConsumerTest {

    @Mock
    private SearchService searchService;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private CandidateEventIndexerConsumer consumer;

    @Test
    @DisplayName("Should parse candidate.profile.updated event and index normalized candidate document")
    void testOnCandidateProfileUpdatedIndexesDocument() {
        String id = UUID.randomUUID().toString();
        String userId = UUID.randomUUID().toString();
        String json = """
                {
                  "id": "%s",
                  "userId": "%s",
                  "firstName": "Asha",
                  "lastName": "Rao",
                  "headline": "Principal Backend Engineer",
                  "summary": "Distributed Java systems",
                  "skills": ["Java", "Kafka", "Kubernetes"],
                  "experienceYears": 9,
                  "currentLocation": "Munich",
                  "openToRelocation": true,
                  "profileVisibility": "PUBLIC"
                }
                """.formatted(id, userId);

        consumer.onCandidateProfileUpdated(json);

        ArgumentCaptor<CandidateDocument> captor = ArgumentCaptor.forClass(CandidateDocument.class);
        verify(searchService, times(1)).indexCandidate(captor.capture());
        CandidateDocument doc = captor.getValue();
        assertEquals(id, doc.getId());
        assertEquals(userId, doc.getUserId());
        assertEquals("Principal Backend Engineer", doc.getHeadline());
        assertEquals(List.of("java", "kafka", "kubernetes"), doc.getSkills());
        assertEquals(9, doc.getExperienceYears());
        assertEquals("PUBLIC", doc.getProfileVisibility());
    }

    @Test
    @DisplayName("Should ignore events missing candidate id or malformed JSON without throwing")
    void testIgnoresBlankIdAndMalformedPayload() {
        consumer.onCandidateProfileUpdated("{\"userId\":\"123\"}");
        consumer.onCandidateProfileUpdated("{not valid json");
        verify(searchService, never()).indexCandidate(any());
    }
}
