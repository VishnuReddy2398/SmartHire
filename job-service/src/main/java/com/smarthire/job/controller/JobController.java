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
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireRecruiterRole(role);
        UUID companyId = UUID.fromString(userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(jobService.createJob(request, companyId));
    }

    @PutMapping("/{id}/publish")
    public ResponseEntity<JobResponse> publishJob(
            @PathVariable UUID id,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireRecruiterRole(role);
        return ResponseEntity.ok(jobService.publishJob(id, UUID.fromString(userId)));
    }

    @PutMapping("/{id}/close")
    public ResponseEntity<JobResponse> closeJob(
            @PathVariable UUID id,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireRecruiterRole(role);
        return ResponseEntity.ok(jobService.closeJob(id, UUID.fromString(userId)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<JobResponse> getJob(@PathVariable UUID id) {
        return ResponseEntity.ok(jobService.getJob(id));
    }

    @GetMapping
    public ResponseEntity<Page<JobResponse>> listJobs(@PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(jobService.getActiveJobs(clampPageable(pageable)));
    }

    @GetMapping("/company")
    public ResponseEntity<Page<JobResponse>> listCompanyJobs(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PageableDefault(size = 20) Pageable pageable) {
        requireRecruiterRole(role);
        return ResponseEntity.ok(jobService.getCompanyJobs(UUID.fromString(userId), clampPageable(pageable)));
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
