package com.smarthire.search.service;

import com.smarthire.search.document.CandidateDocument;
import com.smarthire.search.document.JobDocument;
import com.smarthire.search.repository.CandidateSearchRepository;
import com.smarthire.search.repository.JobSearchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: CQRS READ MODEL & ELASTICSEARCH HYBRID QUERY
 * ====================================================================================
 * 
 * 1. COMMAND QUERY RESPONSIBILITY SEGREGATION (CQRS):
 *    - Write Path: PostgreSQL relational databases handle strict ACID transactions, foreign keys,
 *      and relational integrity for Jobs and Candidates.
 *    - Read / Search Path: Elasticsearch 8.13 serves as the specialized read projection, optimized
 *      for sub-50ms full-text fuzzy queries across thousands of postings.
 * 
 * 2. ELASTICSEARCH NATIVEQUERY WITH FIELD BOOSTING:
 *    - Multi-match query with fuzziness ("AUTO") handles candidate typos and spelling variants.
 *    - Field Weight Boosting:
 *        * Job Title boosted 3x (title^3)
 *        * Required Skills boosted 2x (requiredSkills^2)
 *        * Description scored at 1x
 *    - Filter Clauses: Term filters on location, skill, and status execute as binary bitsets
 *      without scoring overhead, ensuring rapid cacheable lookups.
 * ====================================================================================
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchService {

    private final JobSearchRepository jobSearchRepository;
    private final CandidateSearchRepository candidateSearchRepository;
    private final ElasticsearchOperations elasticsearchOperations;

    public Page<JobDocument> searchJobs(String queryText, String location, String skill, Pageable pageable) {
        var boolQueryBuilder = co.elastic.clients.elasticsearch._types.query_dsl.QueryBuilders.bool();

        if (queryText != null && !queryText.isBlank()) {
            boolQueryBuilder.must(m -> m
                    .multiMatch(mm -> mm
                            .query(queryText)
                            .fields("title^3", "description", "requiredSkills^2")
                            .fuzziness("AUTO")
                    )
            );
        }

        if (location != null && !location.isBlank()) {
            // Execute exact filters in ES filter context so results bypass TF-IDF scoring and leverage bitset filter caching.
            boolQueryBuilder.filter(f -> f.term(t -> t.field("location").value(location.trim())));
        }

        if (skill != null && !skill.isBlank()) {
            boolQueryBuilder.filter(f -> f.term(t -> t.field("requiredSkills").value(skill.trim().toLowerCase())));
        }

        // Exclude DRAFT and CLOSED postings at query time to guarantee eventual-consistency safety during index deletes.
        boolQueryBuilder.filter(f -> f.term(t -> t.field("status").value("ACTIVE")));

        NativeQuery nativeQuery = NativeQuery.builder()
                .withQuery(boolQueryBuilder.build()._toQuery())
                .withPageable(pageable)
                .build();

        SearchHits<JobDocument> searchHits = elasticsearchOperations.search(nativeQuery, JobDocument.class);

        List<JobDocument> content = searchHits.getSearchHits().stream()
                .map(SearchHit::getContent)
                .toList();

        return new PageImpl<>(content, pageable, searchHits.getTotalHits());
    }

    public Page<CandidateDocument> searchCandidates(String queryText, String skill, Pageable pageable) {
        var boolQueryBuilder = co.elastic.clients.elasticsearch._types.query_dsl.QueryBuilders.bool();

        if (queryText != null && !queryText.isBlank()) {
            boolQueryBuilder.must(m -> m
                    .multiMatch(mm -> mm
                            .query(queryText)
                            .fields("headline^3", "summary^2", "skills^2", "firstName", "lastName")
                            .fuzziness("AUTO")
                    )
            );
        }

        if (skill != null && !skill.isBlank()) {
            boolQueryBuilder.filter(f -> f.term(t -> t.field("skills").value(skill.toLowerCase())));
        }

        // Enforce privacy: exclude PRIVATE candidate profiles from search results
        boolQueryBuilder.mustNot(m -> m.term(t -> t.field("profileVisibility").value("PRIVATE")));

        NativeQuery nativeQuery = NativeQuery.builder()
                .withQuery(boolQueryBuilder.build()._toQuery())
                .withPageable(pageable)
                .build();

        SearchHits<CandidateDocument> hits = elasticsearchOperations.search(nativeQuery, CandidateDocument.class);
        List<CandidateDocument> content = hits.getSearchHits().stream().map(SearchHit::getContent).toList();
        return new PageImpl<>(content, pageable, hits.getTotalHits());
    }

    public void indexJob(JobDocument doc) {
        jobSearchRepository.save(doc);
        log.info("Indexed job into Elasticsearch: id={}, title={}", doc.getId(), doc.getTitle());
    }

    public void removeJob(String jobId) {
        jobSearchRepository.deleteById(jobId);
        log.info("Removed job from Elasticsearch: id={}", jobId);
    }

    public void indexCandidate(CandidateDocument doc) {
        candidateSearchRepository.save(doc);
        log.info("Indexed candidate into Elasticsearch: id={}", doc.getId());
    }
}
