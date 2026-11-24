package com.smarthire.search.controller;

import com.smarthire.search.document.CandidateDocument;
import com.smarthire.search.document.JobDocument;
import com.smarthire.search.service.SearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
public class SearchController {

    private final SearchService searchService;

    @GetMapping("/jobs")
    public ResponseEntity<Page<JobDocument>> searchJobs(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String skill,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(searchService.searchJobs(q, location, skill, pageable));
    }

    @GetMapping("/candidates")
    public ResponseEntity<Page<CandidateDocument>> searchCandidates(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String skill,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(searchService.searchCandidates(q, skill, pageable));
    }

    @PostMapping("/jobs/index")
    public ResponseEntity<Void> indexJobManual(@RequestBody JobDocument doc) {
        searchService.indexJob(doc);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/candidates/index")
    public ResponseEntity<Void> indexCandidateManual(@RequestBody CandidateDocument doc) {
        searchService.indexCandidate(doc);
        return ResponseEntity.ok().build();
    }
}
