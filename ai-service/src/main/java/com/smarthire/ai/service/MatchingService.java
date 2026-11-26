package com.smarthire.ai.service;

import com.smarthire.ai.dto.MatchResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: ZERO-COST LLM EVALUATOR WITH HEURISTIC FALLBACK
 * ====================================================================================
 * 
 * 1. PROMPT ENGINEERING WITH STRUCTURED OUTPUT MAPPING:
 *    - Purpose: Accurately scores candidate suitability (0 to 100) against multi-dimensional JD criteria.
 *    - Zero Cost Constraint: Backed by free tier Google Gemini 1.5 Flash (via Spring AI Vertex/Gemini)
 *      and OpenRouter Meta-Llama 3.1 8B Instruct.
 *    - Structured Entity Mapping: Uses Spring AI's `.entity(MatchResult.class)` to validate
 *      the LLM output against the Java record schema directly.
 * 
 * 2. DETERMINISTIC HEURISTIC FALLBACK:
 *    - Resilience: In event of provider rate limits (HTTP 429), quota exhaustion, or network timeouts,
 *      automatically falls back to a deterministic skill-intersection algorithm.
 *    - Prevents false-positive automatic shortlisting while maintaining high system availability.
 * ====================================================================================
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MatchingService {

    private final ChatClient chatClient;

    public MatchResult evaluateMatch(String candidateSummary, List<String> candidateSkills, int candidateExpYears,
                                      String jobTitle, String jobDescription, List<String> requiredSkills) {
        return evaluateMatch("unknown", candidateSummary, candidateSkills, candidateExpYears,
                jobTitle, jobDescription, requiredSkills);
    }

    public MatchResult evaluateMatch(String candidateId, String candidateSummary, List<String> candidateSkills, int candidateExpYears,
                                      String jobTitle, String jobDescription, List<String> requiredSkills) {
        log.info("Evaluating candidate fit candidateId={} against job '{}'", candidateId, jobTitle);

        // Normalize nullable lists up front so prompt formatting never throws NPE before reaching fallback logic.
        List<String> safeReqSkills = requiredSkills != null ? requiredSkills : List.of();
        List<String> safeCandSkills = candidateSkills != null ? candidateSkills : List.of();
        String safeJobDesc = truncate(jobDescription, 4000);
        String safeCandSummary = truncate(candidateSummary, 2500);
        String safeCandidateId = (candidateId != null && !candidateId.isBlank()) ? candidateId : "unknown";

        String prompt = """
                Evaluate candidate suitability for this position.
                
                Job Title: %s
                Required Skills: %s
                Job Description: %s
                
                Candidate Summary: %s
                Candidate Skills: %s
                Experience Years: %d
                
                Score the match from 0 to 100 with clear architectural justification.
                """.formatted(
                truncate(jobTitle, 200),
                String.join(", ", safeReqSkills),
                safeJobDesc,
                safeCandSummary,
                String.join(", ", safeCandSkills),
                Math.max(0, candidateExpYears)
        );

        try {
            MatchResult aiResult = chatClient.prompt()
                    .user(prompt)
                    .call()
                    .entity(MatchResult.class);
            if (aiResult != null) {
                return aiResult;
            }
        } catch (Exception e) {
            log.warn("Match evaluation fallback used: {}", e.getMessage());
        }

        // Deterministic heuristic fallback guarantees availability on LLM 429/timeout and reports exact missing skills.
        List<String> matched = safeReqSkills.stream()
                .filter(req -> safeCandSkills.stream().anyMatch(c -> c.trim().equalsIgnoreCase(req.trim())))
                .toList();
        List<String> missing = safeReqSkills.stream()
                .filter(req -> matched.stream().noneMatch(m -> m.trim().equalsIgnoreCase(req.trim())))
                .toList();
        int matchedCount = matched.size();
        int totalReq = !safeReqSkills.isEmpty() ? safeReqSkills.size() : 1;
        int score = Math.min(100, Math.max(0, (matchedCount * 100) / totalReq));
        String verdict = score >= 75 ? "STRONG_MATCH" : (score >= 60 ? "MODERATE_MATCH" : "LOW_MATCH");

        return new MatchResult(
                safeCandidateId,
                score,
                "Automated heuristic fallback: candidate matches " + matchedCount + " of " + totalReq + " required skills.",
                matched,
                missing,
                verdict
        );
    }

    private String truncate(String value, int maxLen) {
        if (value == null) {
            return "";
        }
        return value.length() > maxLen ? value.substring(0, maxLen) : value;
    }
}
