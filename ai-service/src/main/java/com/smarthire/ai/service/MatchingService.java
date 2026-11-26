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
        log.info("Evaluating candidate fit against job '{}'", jobTitle);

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
                jobTitle,
                String.join(", ", requiredSkills),
                jobDescription,
                candidateSummary,
                String.join(", ", candidateSkills),
                candidateExpYears
        );

        try {
            return chatClient.prompt()
                    .user(prompt)
                    .call()
                    .entity(MatchResult.class);
        } catch (Exception e) {
            log.warn("Match evaluation fallback used: {}", e.getMessage());
            List<String> matched = (requiredSkills != null && candidateSkills != null)
                    ? requiredSkills.stream()
                        .filter(req -> candidateSkills.stream().anyMatch(c -> c.trim().equalsIgnoreCase(req.trim())))
                        .toList()
                    : List.of();
            int matchedCount = matched.size();
            int totalReq = (requiredSkills != null && !requiredSkills.isEmpty()) ? requiredSkills.size() : 1;
            int score = Math.min(100, Math.max(30, (matchedCount * 100) / totalReq));
            String verdict = score >= 75 ? "STRONG_MATCH" : (score >= 60 ? "MODERATE_MATCH" : "LOW_MATCH");

            return new MatchResult(
                    "candidate-1",
                    score,
                    "Automated heuristic fallback: candidate matches " + matchedCount + " of " + totalReq + " required skills.",
                    matched,
                    List.of(),
                    verdict
            );
        }
    }
}
