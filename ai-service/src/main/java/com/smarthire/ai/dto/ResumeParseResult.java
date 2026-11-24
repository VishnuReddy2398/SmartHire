package com.smarthire.ai.dto;

import java.util.List;

public record ResumeParseResult(
        String fullName,
        String email,
        String phone,
        String headline,
        String summary,
        List<String> skills,
        Integer experienceYears,
        List<String> education,
        List<String> certifications
) {}
