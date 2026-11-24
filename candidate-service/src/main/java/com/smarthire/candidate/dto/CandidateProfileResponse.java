package com.smarthire.candidate.dto;

import com.smarthire.candidate.entity.ProfileVisibility;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record CandidateProfileResponse(
        UUID id,
        UUID userId,
        String email,
        String firstName,
        String lastName,
        String phone,
        String headline,
        String summary,
        List<String> skills,
        Integer experienceYears,
        String currentLocation,
        List<String> preferredLocations,
        boolean openToRelocation,
        String linkedinUrl,
        String githubUrl,
        String resumeFileKey,
        ProfileVisibility profileVisibility,
        List<WorkExperienceResponse> experiences,
        Instant createdAt,
        Instant updatedAt
) {
    public record WorkExperienceResponse(
            UUID id,
            String company,
            String title,
            String description,
            LocalDate startDate,
            LocalDate endDate,
            boolean current
    ) {}
}
