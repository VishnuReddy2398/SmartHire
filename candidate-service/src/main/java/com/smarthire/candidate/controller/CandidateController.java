package com.smarthire.candidate.controller;

import com.smarthire.candidate.dto.CandidateProfileRequest;
import com.smarthire.candidate.dto.CandidateProfileResponse;
import com.smarthire.candidate.service.CandidateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: SECURE MULTIPART INGESTION & BOUNDARY DEFENSE
 * ====================================================================================
 *
 * 1. PATH TRAVERSAL DEFENSE:
 *    - Sanitizes filenames with [^a-zA-Z0-9._-] and writes inside configured upload root.
 *
 * 2. MIME & EXTENSION VALIDATION:
 *    - Whitelists only verified resume document types (.pdf, .docx, .doc).
 *
 * 3. SHARED STORAGE & SIZE CAP:
 *    - Enforces 10MB limit and persists into shared PVC / Docker volume (`smarthire.storage.upload-dir`).
 * ====================================================================================
 */
@RestController
@RequestMapping("/api/candidates")
@RequiredArgsConstructor
public class CandidateController {

    private final CandidateService candidateService;

    @Value("${smarthire.storage.upload-dir:${java.io.tmpdir}/smarthire-uploads}")
    private String uploadDir;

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
    public ResponseEntity<CandidateProfileResponse> getProfileById(
            @PathVariable UUID id,
            @RequestHeader("X-User-Id") String requesterId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        return ResponseEntity.ok(candidateService.getProfileById(id, UUID.fromString(requesterId), role));
    }

    @PostMapping("/resume/upload")
    public ResponseEntity<Map<String, String>> uploadResume(
            @RequestParam("file") MultipartFile file,
            @RequestHeader("X-User-Id") String userId) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "File is empty"));
        }

        if (file.getSize() > 10 * 1024 * 1024) {
            return ResponseEntity.badRequest().body(Map.of("error", "File size exceeds 10MB limit"));
        }

        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || originalFilename.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid file name"));
        }

        String sanitizedFilename = originalFilename.replaceAll("[^a-zA-Z0-9._-]", "_");
        String lowerName = sanitizedFilename.toLowerCase();
        if (!lowerName.endsWith(".pdf") && !lowerName.endsWith(".docx") && !lowerName.endsWith(".doc")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Only PDF, DOCX, and DOC resume formats are supported"));
        }

        byte[] fileBytes;
        try {
            fileBytes = file.getBytes();
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Unable to read uploaded file"));
        }
        if (!hasValidDocumentSignature(fileBytes, lowerName)) {
            return ResponseEntity.badRequest().body(Map.of("error", "File content does not match declared document signature"));
        }

        UUID uid = UUID.fromString(userId);
        String storedFilename = UUID.randomUUID() + "_" + sanitizedFilename;
        String fileKey;
        Path destination = null;
        try {
            String baseRoot = (uploadDir != null && !uploadDir.isBlank())
                    ? uploadDir
                    : System.getProperty("java.io.tmpdir") + "/smarthire-uploads";
            // Confine writes under per-user upload root so canonical normalization blocks directory escapes.
            Path baseDir = Paths.get(baseRoot, "resumes", uid.toString()).normalize();
            Files.createDirectories(baseDir);
            destination = baseDir.resolve(storedFilename).normalize();
            if (!destination.startsWith(baseDir)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Invalid file path"));
            }
            Files.write(destination, fileBytes);
            fileKey = destination.toAbsolutePath().toString();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to persist uploaded resume file", e);
        }

        try {
            candidateService.recordResumeUploaded(uid, fileKey, sanitizedFilename);
        } catch (RuntimeException ex) {
            // Roll back the physical file write if DB persistence fails so aborted requests cannot exhaust volume storage.
            try {
                if (destination != null) {
                    Files.deleteIfExists(destination);
                }
            } catch (Exception ignored) {
                // Best-effort orphan cleanup
            }
            throw ex;
        }

        return ResponseEntity.ok(Map.of(
                "message", "Resume uploaded successfully. AI processing queued.",
                "fileKey", fileKey,
                "status", "PROCESSING"
        ));
    }

    private boolean hasValidDocumentSignature(byte[] bytes, String lowerName) {
        if (bytes == null || bytes.length < 4) {
            return false;
        }
        // Inspect file magic bytes instead of trusting client Content-Type or filename extension alone.
        if (lowerName.endsWith(".pdf")) {
            return bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F';
        }
        if (lowerName.endsWith(".docx")) {
            return bytes[0] == 0x50 && bytes[1] == 0x4B && bytes[2] == 0x03 && bytes[3] == 0x04;
        }
        if (lowerName.endsWith(".doc")) {
            return (bytes[0] & 0xFF) == 0xD0 && (bytes[1] & 0xFF) == 0xCF
                    && (bytes[2] & 0xFF) == 0x11 && (bytes[3] & 0xFF) == 0xE0;
        }
        return false;
    }
}
