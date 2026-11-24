package com.smarthire.candidate.dto;

import com.smarthire.candidate.entity.ProfileVisibility;
import jakarta.validation.constraints.NotBlank;

import java.time.LocalDate;
import java.util.List;

public record CandidateProfileRequest(
        @NotBlank(message = "First name is required")
        String firstName,

        @NotBlank(message = "Last name is required")
        String lastName,

        String phone,
        String headline,
        String summary,
        List<String> skills,
        Integer experienceYears,
        String currentLocation,
        List<String> preferredLocations,
        Boolean openToRelocation,
        String linkedinUrl,
        String githubUrl,
        ProfileVisibility profileVisibility,
        List<WorkExperienceDto> experiences
) {
    public record WorkExperienceDto(
            String company,
            String title,
            String description,
            LocalDate startDate,
            LocalDate endDate,
            boolean current
    ) {}
}
