package com.smarthire.search.controller;

import com.smarthire.search.document.CandidateDocument;
import com.smarthire.search.document.JobDocument;
import com.smarthire.search.service.SearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import java.util.Set;

@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
public class SearchController {

    private static final Set<String> RECRUITER_ROLES = Set.of("RECRUITER", "COMPANY", "ADMIN");
    private final SearchService searchService;

    @GetMapping("/jobs")
    public ResponseEntity<Page<JobDocument>> searchJobs(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String skill,
            @PageableDefault(size = 20) Pageable pageable) {
        validateQueryLength(q);
        return ResponseEntity.ok(searchService.searchJobs(q, location, skill, clampPageable(pageable)));
    }

    @GetMapping("/candidates")
    public ResponseEntity<Page<CandidateDocument>> searchCandidates(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String skill,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PageableDefault(size = 20) Pageable pageable) {
        requireRecruiterRole(resolveRole(role));
        validateQueryLength(q);
        return ResponseEntity.ok(searchService.searchCandidates(q, skill, clampPageable(pageable)));
    }

    @PostMapping("/jobs/index")
    public ResponseEntity<Void> indexJobManual(
            @RequestBody JobDocument doc,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireRecruiterRole(resolveRole(role));
        searchService.indexJob(doc);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/candidates/index")
    public ResponseEntity<Void> indexCandidateManual(
            @RequestBody CandidateDocument doc,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireRecruiterRole(resolveRole(role));
        searchService.indexCandidate(doc);
        return ResponseEntity.ok().build();
    }

    private String resolveRole(String headerRole) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            return jwtAuth.getToken().getClaimAsString("role");
        }
        return headerRole;
    }

    private Pageable clampPageable(Pageable pageable) {
        int safeSize = Math.min(100, Math.max(1, pageable.getPageSize()));
        // Keep offset+size within Elasticsearch's 10,000 result-window ceiling to prevent heap OOM and query failures.
        int maxPage = Math.max(0, (10000 / safeSize) - 1);
        int safePage = Math.min(maxPage, Math.max(0, pageable.getPageNumber()));
        if (safeSize != pageable.getPageSize() || safePage != pageable.getPageNumber()) {
            return org.springframework.data.domain.PageRequest.of(safePage, safeSize, pageable.getSort());
        }
        return pageable;
    }

    private void validateQueryLength(String q) {
        if (q != null && q.length() > 200) {
            throw new IllegalArgumentException("Search query cannot exceed 200 characters");
        }
    }

    private void requireRecruiterRole(String role) {
        if (role == null || !RECRUITER_ROLES.contains(role.trim().toUpperCase())) {
            throw new SecurityException("Unauthorized: recruiter or admin role required");
        }
    }
}
