package com.smarthire.ai.controller;

import com.smarthire.ai.agent.RecruiterAgent;
import com.smarthire.ai.dto.*;
import com.smarthire.ai.service.JdEnrichmentService;
import com.smarthire.ai.service.MatchingService;
import com.smarthire.ai.service.ResumeParserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {

    private final ResumeParserService resumeParserService;
    private final JdEnrichmentService jdEnrichmentService;
    private final MatchingService matchingService;
    private final RecruiterAgent recruiterAgent;

    @PostMapping("/parse-resume")
    public ResponseEntity<ResumeParseResult> parseResume(@RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(resumeParserService.parseResume(file));
    }

    @PostMapping("/enrich-jd")
    public ResponseEntity<JdEnrichResult> enrichJobDescription(
            @RequestParam String title,
            @RequestBody String description) {
        return ResponseEntity.ok(jdEnrichmentService.enrichJobDescription(title, description));
    }

    @PostMapping("/match")
    public ResponseEntity<MatchResult> evaluateCandidateMatch(
            @RequestParam String candidateSummary,
            @RequestParam List<String> candidateSkills,
            @RequestParam int candidateExpYears,
            @RequestParam String jobTitle,
            @RequestParam String jobDescription,
            @RequestParam List<String> requiredSkills) {
        return ResponseEntity.ok(matchingService.evaluateMatch(
                candidateSummary, candidateSkills, candidateExpYears,
                jobTitle, jobDescription, requiredSkills
        ));
    }

    @PostMapping("/chat")
    public ResponseEntity<ChatResponse> chatWithRecruiterAgent(@RequestBody ChatRequest request) {
        return ResponseEntity.ok(recruiterAgent.handleChat(request));
    }
}
