package com.smarthire.ai.dto;

import java.util.List;

public record MatchResult(
        String candidateId,
        int score, // 0 to 100
        String reasoning,
        List<String> matchedSkills,
        List<String> missingSkills,
        String recommendation // STRONG_MATCH, MODERATE_MATCH, WEAK_MATCH
) {}
