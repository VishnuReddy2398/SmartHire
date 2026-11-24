package com.smarthire.ai.dto;

import java.util.List;

public record JdEnrichResult(
        List<String> requiredSkills,
        List<String> niceToHaveSkills,
        String seniorityLevel,
        List<String> techStack,
        String domain,
        boolean remoteFriendly
) {}
