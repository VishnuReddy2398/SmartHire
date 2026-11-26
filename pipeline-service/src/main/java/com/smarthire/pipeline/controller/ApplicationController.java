package com.smarthire.pipeline.controller;

import com.smarthire.pipeline.dto.ApplicationResponse;
import com.smarthire.pipeline.dto.ApplyRequest;
import com.smarthire.pipeline.dto.StatusTransitionRequest;
import com.smarthire.pipeline.entity.ApplicationEvent;
import com.smarthire.pipeline.repository.ApplicationRepository;
import com.smarthire.pipeline.saga.PipelineSagaService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/applications")
@RequiredArgsConstructor
public class ApplicationController {

    private static final Set<String> RECRUITER_ROLES = Set.of("RECRUITER", "COMPANY", "ADMIN");

    private final PipelineSagaService sagaService;
    private final ApplicationRepository applicationRepository;

    @PostMapping("/apply")
    public ResponseEntity<ApplicationResponse> apply(
            @Valid @RequestBody ApplyRequest request,
            @RequestHeader("X-User-Id") String candidateUserId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        if (role == null || (!"CANDIDATE".equalsIgnoreCase(role.trim()) && !"ADMIN".equalsIgnoreCase(role.trim()))) {
            throw new SecurityException("Unauthorized: only candidates can apply for jobs");
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(sagaService.applyForJob(request, UUID.fromString(candidateUserId)));
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<ApplicationResponse> transitionStatus(
            @PathVariable UUID id,
            @Valid @RequestBody StatusTransitionRequest request,
            @RequestHeader("X-User-Id") String actorUserId,
            @RequestHeader("X-User-Role") String role) {
        return ResponseEntity.ok(sagaService.transitionStatus(
                id, request.targetStatus(), request.reason(), role, UUID.fromString(actorUserId)));
    }

    @GetMapping("/job/{jobId}")
    public ResponseEntity<Page<ApplicationResponse>> getApplicationsForJob(
            @PathVariable UUID jobId,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PageableDefault(size = 20) Pageable pageable) {
        requireRecruiterRole(role);
        Pageable safePage = clampPageable(pageable);
        if ("ADMIN".equalsIgnoreCase(role.trim())) {
            return ResponseEntity.ok(applicationRepository.findByJobId(jobId, safePage).map(sagaService::mapToResponse));
        }
        return ResponseEntity.ok(applicationRepository.findByJobIdAndCompanyId(jobId, UUID.fromString(userId), safePage)
                .map(sagaService::mapToResponse));
    }

    @GetMapping("/company/mine")
    public ResponseEntity<Page<ApplicationResponse>> getCompanyApplications(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PageableDefault(size = 50) Pageable pageable) {
        requireRecruiterRole(role);
        return ResponseEntity.ok(applicationRepository.findByCompanyId(UUID.fromString(userId), clampPageable(pageable))
                .map(sagaService::mapToResponse));
    }

    @GetMapping("/candidate/mine")
    public ResponseEntity<Page<ApplicationResponse>> getMyApplications(
            @RequestHeader("X-User-Id") String candidateUserId,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(applicationRepository.findByCandidateId(UUID.fromString(candidateUserId), clampPageable(pageable))
                .map(sagaService::mapToResponse));
    }

    @GetMapping("/{id}/events")
    public ResponseEntity<List<ApplicationEvent>> getApplicationHistory(
            @PathVariable UUID id,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        return ResponseEntity.ok(sagaService.getApplicationHistory(id, UUID.fromString(userId), role));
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
