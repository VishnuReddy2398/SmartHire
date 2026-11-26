package com.smarthire.job.controller;

import com.smarthire.job.dto.JobCreateRequest;
import com.smarthire.job.dto.JobResponse;
import com.smarthire.job.service.JobService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/jobs")
@RequiredArgsConstructor
public class JobController {

    private static final Set<String> RECRUITER_ROLES = Set.of("RECRUITER", "COMPANY", "ADMIN");
    private final JobService jobService;

    @PostMapping
    public ResponseEntity<JobResponse> createJob(
            @Valid @RequestBody JobCreateRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireRecruiterRole(resolveRole(role));
        UUID companyId = resolveUserId(userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(jobService.createJob(request, companyId));
    }

    @PutMapping("/{id}/publish")
    public ResponseEntity<JobResponse> publishJob(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireRecruiterRole(resolveRole(role));
        return ResponseEntity.ok(jobService.publishJob(id, resolveUserId(userId)));
    }

    @PutMapping("/{id}/close")
    public ResponseEntity<JobResponse> closeJob(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireRecruiterRole(resolveRole(role));
        return ResponseEntity.ok(jobService.closeJob(id, resolveUserId(userId)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<JobResponse> getJob(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        UUID requesterId = null;
        try {
            requesterId = resolveUserId(userId);
        } catch (IllegalArgumentException | SecurityException ignored) {
            // Unauthenticated callers may still view ACTIVE public postings.
        }
        return ResponseEntity.ok(jobService.getJob(id, requesterId, resolveRole(role)));
    }

    @GetMapping
    public ResponseEntity<Page<JobResponse>> listJobs(@PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(jobService.getActiveJobs(clampPageable(pageable)));
    }

    @GetMapping("/company")
    public ResponseEntity<Page<JobResponse>> listCompanyJobs(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PageableDefault(size = 20) Pageable pageable) {
        requireRecruiterRole(resolveRole(role));
        return ResponseEntity.ok(jobService.getCompanyJobs(resolveUserId(userId), clampPageable(pageable)));
    }

    // Prefer verified JWT claims over mutable HTTP headers whenever Spring Security populated a JwtAuthenticationToken.
    private UUID resolveUserId(String headerUserId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            return UUID.fromString(jwtAuth.getToken().getSubject());
        }
        if (headerUserId == null || headerUserId.isBlank()) {
            throw new SecurityException("Missing authenticated user identity");
        }
        return UUID.fromString(headerUserId);
    }

    private String resolveRole(String headerRole) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            return jwtAuth.getToken().getClaimAsString("role");
        }
        return headerRole;
    }

    private Pageable clampPageable(Pageable pageable) {
        if (pageable.getPageSize() > 100) {
            return org.springframework.data.domain.PageRequest.of(
                    Math.max(0, pageable.getPageNumber()), 100, pageable.getSort());
        }
        return pageable;
    }

    private void requireRecruiterRole(String role) {
        if (role == null || !RECRUITER_ROLES.contains(role.trim().toUpperCase())) {
            throw new SecurityException("Unauthorized: recruiter or company role required");
        }
    }
}
