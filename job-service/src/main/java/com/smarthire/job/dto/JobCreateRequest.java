package com.smarthire.job.dto;

import com.smarthire.job.entity.JobType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record JobCreateRequest(
        @NotBlank(message = "Job title is required")
        @Size(max = 200)
        String title,

        @NotBlank(message = "Description is required")
        String description,

        @NotNull(message = "Required skills list is required")
        List<String> requiredSkills,

        List<String> niceToHaveSkills,

        @NotBlank(message = "Location is required")
        String location,

        @NotNull(message = "Job type is required")
        JobType jobType,

        Integer experienceMinYears,
        Integer experienceMaxYears,
        BigDecimal salaryMin,
        BigDecimal salaryMax,
        String currency
) {}
