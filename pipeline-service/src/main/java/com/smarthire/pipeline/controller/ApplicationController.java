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
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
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
            @RequestHeader(value = "X-User-Id", required = false) String candidateUserId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestHeader(value = "X-User-Email", required = false) String email) {
        String effectiveRole = resolveRole(role);
        if (effectiveRole == null || (!"CANDIDATE".equalsIgnoreCase(effectiveRole.trim()) && !"ADMIN".equalsIgnoreCase(effectiveRole.trim()))) {
            throw new SecurityException("Unauthorized: only candidates can apply for jobs");
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(sagaService.applyForJob(request, resolveUserId(candidateUserId), resolveEmail(email)));
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<ApplicationResponse> transitionStatus(
            @PathVariable UUID id,
            @Valid @RequestBody StatusTransitionRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String actorUserId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        return ResponseEntity.ok(sagaService.transitionStatus(
                id, request.targetStatus(), request.reason(), resolveRole(role), resolveUserId(actorUserId)));
    }

    @GetMapping("/job/{jobId}")
    public ResponseEntity<Page<ApplicationResponse>> getApplicationsForJob(
            @PathVariable UUID jobId,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PageableDefault(size = 20) Pageable pageable) {
        String effectiveRole = resolveRole(role);
        requireRecruiterRole(effectiveRole);
        Pageable safePage = clampPageable(pageable);
        if ("ADMIN".equalsIgnoreCase(effectiveRole.trim())) {
            return ResponseEntity.ok(applicationRepository.findByJobId(jobId, safePage).map(sagaService::mapToResponse));
        }
        return ResponseEntity.ok(applicationRepository.findByJobIdAndCompanyId(jobId, resolveUserId(userId), safePage)
                .map(sagaService::mapToResponse));
    }

    @GetMapping("/company/mine")
    public ResponseEntity<Page<ApplicationResponse>> getCompanyApplications(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PageableDefault(size = 50) Pageable pageable) {
        requireRecruiterRole(resolveRole(role));
        return ResponseEntity.ok(applicationRepository.findByCompanyId(resolveUserId(userId), clampPageable(pageable))
                .map(sagaService::mapToResponse));
    }

    @GetMapping("/candidate/mine")
    public ResponseEntity<Page<ApplicationResponse>> getMyApplications(
            @RequestHeader(value = "X-User-Id", required = false) String candidateUserId,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(applicationRepository.findByCandidateId(resolveUserId(candidateUserId), clampPageable(pageable))
                .map(sagaService::mapToResponse));
    }

    @GetMapping("/{id}/events")
    public ResponseEntity<List<ApplicationEvent>> getApplicationHistory(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        return ResponseEntity.ok(sagaService.getApplicationHistory(id, resolveUserId(userId), resolveRole(role)));
    }

    // Bind identity strictly to the verified JWT principal when authenticated so direct east-west header spoofing fails.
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

    private String resolveEmail(String headerEmail) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            return jwtAuth.getToken().getClaimAsString("email");
        }
        return headerEmail;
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
