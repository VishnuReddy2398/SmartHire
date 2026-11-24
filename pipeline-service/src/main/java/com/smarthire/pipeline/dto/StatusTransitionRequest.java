package com.smarthire.pipeline.dto;

import com.smarthire.pipeline.entity.ApplicationStatus;
import jakarta.validation.constraints.NotNull;

public record StatusTransitionRequest(
        @NotNull(message = "Target status is required")
        ApplicationStatus targetStatus,
        String reason
) {}
