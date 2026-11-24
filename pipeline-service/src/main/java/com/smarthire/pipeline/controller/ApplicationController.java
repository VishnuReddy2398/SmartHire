package com.smarthire.pipeline.controller;

import com.smarthire.pipeline.dto.ApplicationResponse;
import com.smarthire.pipeline.dto.ApplyRequest;
import com.smarthire.pipeline.dto.StatusTransitionRequest;
import com.smarthire.pipeline.entity.Application;
import com.smarthire.pipeline.entity.ApplicationEvent;
import com.smarthire.pipeline.repository.ApplicationEventRepository;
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
import java.util.UUID;

@RestController
@RequestMapping("/api/applications")
@RequiredArgsConstructor
public class ApplicationController {

    private final PipelineSagaService sagaService;
    private final ApplicationRepository applicationRepository;
    private final ApplicationEventRepository eventRepository;

    @PostMapping("/apply")
    public ResponseEntity<ApplicationResponse> apply(
            @Valid @RequestBody ApplyRequest request,
            @RequestHeader("X-User-Id") String candidateUserId) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(sagaService.applyForJob(request, UUID.fromString(candidateUserId)));
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<ApplicationResponse> transitionStatus(
            @PathVariable UUID id,
            @Valid @RequestBody StatusTransitionRequest request,
            @RequestHeader(value = "X-User-Role", defaultValue = "RECRUITER") String role) {
        return ResponseEntity.ok(sagaService.transitionStatus(id, request.targetStatus(), request.reason(), role));
    }

    @GetMapping("/job/{jobId}")
    public ResponseEntity<Page<ApplicationResponse>> getApplicationsForJob(
            @PathVariable UUID jobId,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(applicationRepository.findByJobId(jobId, pageable).map(sagaService::mapToResponse));
    }

    @GetMapping("/candidate/mine")
    public ResponseEntity<Page<ApplicationResponse>> getMyApplications(
            @RequestHeader("X-User-Id") String candidateUserId,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(applicationRepository.findByCandidateId(UUID.fromString(candidateUserId), pageable)
                .map(sagaService::mapToResponse));
    }

    @GetMapping("/{id}/events")
    public ResponseEntity<List<ApplicationEvent>> getApplicationHistory(@PathVariable UUID id) {
        return ResponseEntity.ok(eventRepository.findByApplicationIdOrderByCreatedAtAsc(id));
    }
}
