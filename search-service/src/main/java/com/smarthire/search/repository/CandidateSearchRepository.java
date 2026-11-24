package com.smarthire.search.repository;

import com.smarthire.search.document.CandidateDocument;
import org.springframework.data.elasticsearch.repository.ElasticsearchRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CandidateSearchRepository extends ElasticsearchRepository<CandidateDocument, String> {
    List<CandidateDocument> findBySkillsContaining(String skill);
}
