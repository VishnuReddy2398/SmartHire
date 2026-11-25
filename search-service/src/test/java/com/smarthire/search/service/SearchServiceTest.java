package com.smarthire.search.service;

import com.smarthire.search.document.CandidateDocument;
import com.smarthire.search.document.JobDocument;
import com.smarthire.search.repository.CandidateSearchRepository;
import com.smarthire.search.repository.JobSearchRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;

import java.util.List;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SearchServiceTest {

    @Mock
    private JobSearchRepository jobSearchRepository;

    @Mock
    private CandidateSearchRepository candidateSearchRepository;

    @Mock
    private ElasticsearchOperations elasticsearchOperations;

    @InjectMocks
    private SearchService searchService;

    @Test
    @DisplayName("Should index and remove job document in Elasticsearch")
    void testIndexAndRemoveJob() {
        JobDocument jobDoc = JobDocument.builder()
                .id("job-123")
                .companyId("comp-456")
                .title("Senior Cloud Architect")
                .description("Designing microservices with Spring Cloud and Kafka")
                .requiredSkills(List.of("Java", "Kafka", "AWS"))
                .location("Frankfurt")
                .status("ACTIVE")
                .build();

        searchService.indexJob(jobDoc);
        verify(jobSearchRepository, times(1)).save(jobDoc);

        searchService.removeJob("job-123");
        verify(jobSearchRepository, times(1)).deleteById("job-123");
    }

    @Test
    @DisplayName("Should index candidate document into Elasticsearch")
    void testIndexCandidate() {
        CandidateDocument candidateDoc = CandidateDocument.builder()
                .id("cand-789")
                .userId("user-101")
                .firstName("Alex")
                .lastName("Smith")
                .headline("Staff Software Engineer")
                .skills(List.of("Java", "Spring Boot", "Docker"))
                .build();

        searchService.indexCandidate(candidateDoc);
        verify(candidateSearchRepository, times(1)).save(candidateDoc);
    }
}
