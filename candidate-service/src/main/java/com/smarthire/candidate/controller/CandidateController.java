package com.smarthire.candidate.controller;

import com.smarthire.candidate.dto.CandidateProfileRequest;
import com.smarthire.candidate.dto.CandidateProfileResponse;
import com.smarthire.candidate.service.CandidateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/candidates")
@RequiredArgsConstructor
public class CandidateController {

    private final CandidateService candidateService;

    @PostMapping("/profile")
    public ResponseEntity<CandidateProfileResponse> saveProfile(
            @Valid @RequestBody CandidateProfileRequest request,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader(value = "X-User-Email", required = false) String email) {
        UUID uid = UUID.fromString(userId);
        String userEmail = email != null ? email : "candidate@smarthire.internal";
        return ResponseEntity.ok(candidateService.createOrUpdateProfile(request, uid, userEmail));
    }

    @GetMapping("/profile")
    public ResponseEntity<CandidateProfileResponse> getMyProfile(
            @RequestHeader("X-User-Id") String userId) {
        return ResponseEntity.ok(candidateService.getProfileByUserId(UUID.fromString(userId)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<CandidateProfileResponse> getProfileById(@PathVariable UUID id) {
        return ResponseEntity.ok(candidateService.getProfileById(id));
    }

    @PostMapping("/resume/upload")
    public ResponseEntity<Map<String, String>> uploadResume(
            @RequestParam("file") MultipartFile file,
            @RequestHeader("X-User-Id") String userId) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "File is empty"));
        }

        UUID uid = UUID.fromString(userId);
        String fileKey = "resumes/" + uid + "/" + UUID.randomUUID() + "_" + file.getOriginalFilename();

        candidateService.recordResumeUploaded(uid, fileKey, file.getOriginalFilename());

        return ResponseEntity.ok(Map.of(
                "message", "Resume uploaded successfully. AI processing queued.",
                "fileKey", fileKey,
                "status", "PROCESSING"
        ));
    }
}
