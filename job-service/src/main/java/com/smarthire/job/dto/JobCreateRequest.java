package com.smarthire.job.dto;

import com.smarthire.job.entity.JobType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record JobCreateRequest(
        @NotBlank(message = "Job title is required")
        @Size(max = 200, message = "Job title cannot exceed 200 characters")
        String title,

        @NotBlank(message = "Description is required")
        @Size(max = 20000, message = "Description cannot exceed 20000 characters")
        String description,

        @NotNull(message = "Required skills list is required")
        @Size(max = 50, message = "Required skills cannot exceed 50 items")
        List<@Size(max = 60) String> requiredSkills,

        @Size(max = 50)
        List<@Size(max = 60) String> niceToHaveSkills,

        @NotBlank(message = "Location is required")
        @Size(max = 120, message = "Location cannot exceed 120 characters")
        String location,

        @NotNull(message = "Job type is required")
        JobType jobType,

        @Min(value = 0, message = "Minimum experience years cannot be negative")
        @Max(value = 70, message = "Minimum experience years cannot exceed 70")
        Integer experienceMinYears,

        @Min(value = 0, message = "Maximum experience years cannot be negative")
        @Max(value = 70, message = "Maximum experience years cannot exceed 70")
        Integer experienceMaxYears,

        @DecimalMin(value = "0.0", message = "Minimum salary cannot be negative")
        BigDecimal salaryMin,

        @DecimalMin(value = "0.0", message = "Maximum salary cannot be negative")
        BigDecimal salaryMax,

        @Size(max = 10, message = "Currency code cannot exceed 10 characters")
        String currency
) {
    @AssertTrue(message = "Maximum experience years must be greater than or equal to minimum experience years")
    public boolean isValidExperienceRange() {
        return experienceMinYears == null || experienceMaxYears == null || experienceMaxYears >= experienceMinYears;
    }

    @AssertTrue(message = "Maximum salary must be greater than or equal to minimum salary")
    public boolean isValidSalaryRange() {
        return salaryMin == null || salaryMax == null || salaryMax.compareTo(salaryMin) >= 0;
    }
}
