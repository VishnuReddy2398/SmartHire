package com.smarthire.job.dto;

import com.smarthire.job.entity.JobStatus;
import com.smarthire.job.entity.JobType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record JobResponse(
        UUID id,
        UUID companyId,
        String title,
        String description,
        List<String> requiredSkills,
        List<String> niceToHaveSkills,
        String location,
        JobType jobType,
        Integer experienceMinYears,
        Integer experienceMaxYears,
        BigDecimal salaryMin,
        BigDecimal salaryMax,
        String currency,
        JobStatus status,
        Instant createdAt,
        Instant updatedAt
) {}
