package com.smarthire.search.repository;

import com.smarthire.search.document.JobDocument;
import org.springframework.data.elasticsearch.repository.ElasticsearchRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface JobSearchRepository extends ElasticsearchRepository<JobDocument, String> {
    List<JobDocument> findByLocation(String location);
    List<JobDocument> findByRequiredSkillsContaining(String skill);
}
