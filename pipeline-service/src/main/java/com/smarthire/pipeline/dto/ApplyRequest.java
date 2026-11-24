package com.smarthire.pipeline.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ApplyRequest(
        @NotNull(message = "Job ID is required")
        UUID jobId,

        @NotNull(message = "Company ID is required")
        UUID companyId
) {}
