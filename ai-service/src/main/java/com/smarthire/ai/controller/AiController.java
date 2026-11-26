package com.smarthire.ai.controller;

import com.smarthire.ai.agent.RecruiterAgent;
import com.smarthire.ai.dto.*;
import com.smarthire.ai.service.JdEnrichmentService;
import com.smarthire.ai.service.MatchingService;
import com.smarthire.ai.service.ResumeParserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {

    private static final Set<String> RECRUITER_ROLES = Set.of("RECRUITER", "COMPANY", "ADMIN");

    private final ResumeParserService resumeParserService;
    private final JdEnrichmentService jdEnrichmentService;
    private final MatchingService matchingService;
    private final RecruiterAgent recruiterAgent;

    @PostMapping("/parse-resume")
    public ResponseEntity<ResumeParseResult> parseResume(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded resume file cannot be empty");
        }
        if (file.getSize() > 10 * 1024 * 1024) {
            throw new IllegalArgumentException("Uploaded resume exceeds 10MB limit");
        }
        return ResponseEntity.ok(resumeParserService.parseResume(file));
    }

    @PostMapping("/enrich-jd")
    public ResponseEntity<JdEnrichResult> enrichJobDescription(
            @RequestParam String title,
            @RequestBody String description,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireRecruiterRole(resolveRole(role));
        if (title == null || title.isBlank() || title.length() > 200) {
            throw new IllegalArgumentException("Invalid job title");
        }
        if (description == null || description.isBlank() || description.length() > 20000) {
            throw new IllegalArgumentException("Job description must be between 1 and 20000 characters");
        }
        return ResponseEntity.ok(jdEnrichmentService.enrichJobDescription(title.trim(), description));
    }

    @PostMapping("/match")
    public ResponseEntity<MatchResult> evaluateCandidateMatch(
            @RequestParam String candidateSummary,
            @RequestParam List<String> candidateSkills,
            @RequestParam int candidateExpYears,
            @RequestParam String jobTitle,
            @RequestParam String jobDescription,
            @RequestParam List<String> requiredSkills,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        requireRecruiterRole(resolveRole(role));
        // Bound prompt fields and skill arrays so abusive payloads cannot trigger LLM token exhaustion or cost spikes.
        if (candidateExpYears < 0 || candidateExpYears > 70) {
            throw new IllegalArgumentException("Experience years must be between 0 and 70");
        }
        if (jobTitle == null || jobTitle.isBlank() || jobTitle.length() > 200) {
            throw new IllegalArgumentException("Job title must be between 1 and 200 characters");
        }
        if (candidateSummary != null && candidateSummary.length() > 5000) {
            throw new IllegalArgumentException("Candidate summary cannot exceed 5000 characters");
        }
        if (jobDescription != null && jobDescription.length() > 10000) {
            throw new IllegalArgumentException("Job description cannot exceed 10000 characters");
        }
        return ResponseEntity.ok(matchingService.evaluateMatch(
                candidateSummary, candidateSkills, candidateExpYears,
                jobTitle, jobDescription, requiredSkills
        ));
    }

    @PostMapping("/chat")
    public ResponseEntity<ChatResponse> chatWithRecruiterAgent(
            @RequestBody ChatRequest request,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireRecruiterRole(resolveRole(role));
        if (request == null || request.query() == null || request.query().isBlank() || request.query().length() > 1000) {
            throw new IllegalArgumentException("Chat query must be between 1 and 1000 characters");
        }
        // Forward caller Bearer JWT when calling search-service so east-west RAG queries stay cleanly authenticated.
        if (authorization != null && !authorization.isBlank()) {
            return ResponseEntity.ok(recruiterAgent.handleChat(request, authorization));
        }
        return ResponseEntity.ok(recruiterAgent.handleChat(request));
    }

    private String resolveRole(String headerRole) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            return jwtAuth.getToken().getClaimAsString("role");
        }
        return headerRole;
    }

    private void requireRecruiterRole(String role) {
        if (role == null || !RECRUITER_ROLES.contains(role.trim().toUpperCase())) {
            throw new SecurityException("Unauthorized: recruiter or admin role required");
        }
    }
}
