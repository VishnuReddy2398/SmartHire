package com.smarthire.ai.service;

import com.smarthire.ai.dto.MatchResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.List;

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
