package com.smarthire.pipeline.dto;

import com.smarthire.pipeline.entity.ApplicationStatus;
import java.time.Instant;
import java.util.UUID;

public record ApplicationResponse(
        UUID id,
        UUID jobId,
        UUID candidateId,
        UUID companyId,
        ApplicationStatus status,
        Integer aiMatchScore,
        String aiMatchReason,
        String rejectionReason,
        Instant createdAt,
        Instant updatedAt
) {}
