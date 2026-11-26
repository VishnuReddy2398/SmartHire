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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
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

    @Test
    @DisplayName("Should execute fuzzy multi-match search for jobs with filters")
    void testSearchJobs() {
        JobDocument jobDoc = JobDocument.builder()
                .id("job-123")
                .title("Senior Cloud Architect")
                .location("Berlin")
                .status("ACTIVE")
                .build();

        SearchHits<JobDocument> searchHits = mock(SearchHits.class);
        SearchHit<JobDocument> hit = mock(SearchHit.class);
        when(hit.getContent()).thenReturn(jobDoc);
        when(searchHits.getSearchHits()).thenReturn(List.of(hit));
        when(searchHits.getTotalHits()).thenReturn(1L);
        when(elasticsearchOperations.search(any(org.springframework.data.elasticsearch.core.query.Query.class), eq(JobDocument.class))).thenReturn(searchHits);

        Page<JobDocument> page = searchService.searchJobs("Architect", "Berlin", "java", PageRequest.of(0, 10));

        assertNotNull(page);
        assertEquals(1, page.getTotalElements());
        assertEquals("Senior Cloud Architect", page.getContent().get(0).getTitle());
    }

    @Test
    @DisplayName("Should execute full-text candidate search with skill filter")
    void testSearchCandidates() {
        CandidateDocument candidateDoc = CandidateDocument.builder()
                .id("cand-789")
                .firstName("Alex")
                .lastName("Smith")
                .headline("Staff Software Engineer")
                .build();

        SearchHits<CandidateDocument> searchHits = mock(SearchHits.class);
        SearchHit<CandidateDocument> hit = mock(SearchHit.class);
        when(hit.getContent()).thenReturn(candidateDoc);
        when(searchHits.getSearchHits()).thenReturn(List.of(hit));
        when(searchHits.getTotalHits()).thenReturn(1L);
        when(elasticsearchOperations.search(any(org.springframework.data.elasticsearch.core.query.Query.class), eq(CandidateDocument.class))).thenReturn(searchHits);

        Page<CandidateDocument> page = searchService.searchCandidates("Engineer", "java", PageRequest.of(0, 10));

        assertNotNull(page);
        assertEquals(1, page.getTotalElements());
        assertEquals("Alex", page.getContent().get(0).getFirstName());
    }
}
