package com.smarthire.candidate.dto;

import com.smarthire.candidate.entity.ProfileVisibility;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record CandidateProfileRequest(
        @NotBlank(message = "First name is required")
        @Size(max = 80, message = "First name cannot exceed 80 characters")
        String firstName,

        @NotBlank(message = "Last name is required")
        @Size(max = 80, message = "Last name cannot exceed 80 characters")
        String lastName,

        @Size(max = 30, message = "Phone cannot exceed 30 characters")
        String phone,

        @Size(max = 200, message = "Headline cannot exceed 200 characters")
        String headline,

        @Size(max = 10000, message = "Summary cannot exceed 10000 characters")
        String summary,

        @Size(max = 100, message = "Too many skills supplied")
        List<@Size(max = 60) String> skills,

        @Min(value = 0, message = "Experience years must be non-negative")
        @Max(value = 70, message = "Experience years cannot exceed 70")
        Integer experienceYears,

        @Size(max = 120, message = "Location cannot exceed 120 characters")
        String currentLocation,

        @Size(max = 20)
        List<@Size(max = 60) String> preferredLocations,

        Boolean openToRelocation,

        @Size(max = 250, message = "LinkedIn URL cannot exceed 250 characters")
        String linkedinUrl,

        @Size(max = 250, message = "GitHub URL cannot exceed 250 characters")
        String githubUrl,

        ProfileVisibility profileVisibility,

        @Valid
        @Size(max = 30)
        List<WorkExperienceDto> experiences
) {
    public record WorkExperienceDto(
            @NotBlank(message = "Company is required")
            @Size(max = 150, message = "Company cannot exceed 150 characters")
            String company,

            @NotBlank(message = "Job title is required")
            @Size(max = 120, message = "Title cannot exceed 120 characters")
            String title,

            @Size(max = 5000, message = "Experience description cannot exceed 5000 characters")
            String description,

            @NotNull(message = "Start date is required")
            LocalDate startDate,

            LocalDate endDate,
            boolean current
    ) {}
}
