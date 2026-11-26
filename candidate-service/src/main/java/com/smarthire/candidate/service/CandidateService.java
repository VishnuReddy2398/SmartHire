package com.smarthire.candidate.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.candidate.dto.CandidateProfileRequest;
import com.smarthire.candidate.dto.CandidateProfileResponse;
import com.smarthire.candidate.entity.CandidateProfile;
import com.smarthire.candidate.entity.WorkExperience;
import com.smarthire.candidate.exception.ResourceNotFoundException;
import com.smarthire.candidate.repository.CandidateProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: EVENT-DRIVEN ASYNCHRONOUS DATA ENRICHMENT
 * ====================================================================================
 * 
 * 1. ASYNCHRONOUS CV INGESTION WORKFLOW:
 *    - Problem Solved: Parsing PDFs and invoking LLMs takes 2 to 10 seconds. Blocking
 *      a candidate's HTTP upload request degrades server throughput and causes browser timeouts.
 *    - Solution: The candidate upload endpoint saves metadata and emits a `candidate.resume.uploaded`
 *      Kafka event immediately (< 50ms HTTP latency).
 * 
 * 2. COMPENSATING ASYNC CONSUMER PATTERN:
 *    - The AI microservice parses the resume asynchronously in the background.
 *    - Once extraction completes, it emits `ai.resume.parsed`.
 *    - This service's `@KafkaListener` receives the structured skills, headline, and summary,
 *      automatically enriching the CandidateProfile entity without user intervention.
 * ====================================================================================
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CandidateService {

    private final CandidateProfileRepository profileRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @Value("${kafka.topics.candidate-resume-uploaded:candidate.resume.uploaded}")
    private String resumeUploadedTopic;

    @Value("${kafka.topics.candidate-profile-updated:candidate.profile.updated}")
    private String profileUpdatedTopic;

    @Transactional
    public CandidateProfileResponse createOrUpdateProfile(CandidateProfileRequest req, UUID userId, String email) {
        CandidateProfile profile = profileRepository.findByUserId(userId)
                .orElse(CandidateProfile.builder()
                        .userId(userId)
                        .email(email)
                        .build());

        profile.setFirstName(req.firstName());
        profile.setLastName(req.lastName());
        profile.setPhone(req.phone());
        profile.setHeadline(req.headline());
        profile.setSummary(req.summary());
        if (req.skills() != null) {
            profile.setSkills(String.join(",", req.skills()));
        }
        profile.setExperienceYears(req.experienceYears());
        profile.setCurrentLocation(req.currentLocation());
        if (req.preferredLocations() != null) {
            profile.setPreferredLocations(String.join(",", req.preferredLocations()));
        }
        if (req.openToRelocation() != null) {
            profile.setOpenToRelocation(req.openToRelocation());
        }
        profile.setLinkedinUrl(req.linkedinUrl());
        profile.setGithubUrl(req.githubUrl());
        if (req.profileVisibility() != null) {
            profile.setProfileVisibility(req.profileVisibility());
        }

        if (req.experiences() != null) {
            profile.getExperiences().clear();
            for (var expDto : req.experiences()) {
                WorkExperience exp = WorkExperience.builder()
                        .profile(profile)
                        .company(expDto.company())
                        .title(expDto.title())
                        .description(expDto.description())
                        .startDate(expDto.startDate())
                        .endDate(expDto.endDate())
                        .current(expDto.current())
                        .build();
                profile.getExperiences().add(exp);
            }
        }

        profile = profileRepository.save(profile);
        CandidateProfileResponse response = mapToResponse(profile);
        publishProfileUpdated(response);
        log.info("Saved candidate profile: userId={}", userId);
        return response;
    }

    @Transactional(readOnly = true)
    public CandidateProfileResponse getProfileByUserId(UUID userId) {
        CandidateProfile profile = profileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found for user: " + userId));
        return mapToResponse(profile);
    }

    @Transactional(readOnly = true)
    public CandidateProfileResponse getProfileById(UUID id) {
        CandidateProfile profile = profileRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found: " + id));
        return mapToResponse(profile);
    }

    @Transactional(readOnly = true)
    public CandidateProfileResponse getProfileById(UUID id, UUID requesterId, String role) {
        CandidateProfile profile = profileRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found: " + id));

        boolean isOwner = requesterId != null && requesterId.equals(profile.getUserId());
        boolean isAdmin = "ADMIN".equalsIgnoreCase(role);
        boolean isRecruiter = "RECRUITER".equalsIgnoreCase(role) || "COMPANY".equalsIgnoreCase(role);

        // Enforce row-level visibility so candidates can hide or restrict profiles even against authenticated peers.
        com.smarthire.candidate.entity.ProfileVisibility visibility = profile.getProfileVisibility();
        if (visibility == com.smarthire.candidate.entity.ProfileVisibility.PRIVATE && !isOwner && !isAdmin) {
            throw new SecurityException("This candidate profile is private");
        }
        if (visibility == com.smarthire.candidate.entity.ProfileVisibility.RECRUITER_ONLY && !isOwner && !isAdmin && !isRecruiter) {
            throw new SecurityException("Unauthorized: profile visible to recruiters only");
        }
        return mapToResponse(profile);
    }

    @Transactional
    public void recordResumeUploaded(UUID userId, String fileKey, String originalFilename) {
        CandidateProfile profile = profileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found for user: " + userId));

        profile.setResumeFileKey(fileKey);
        profileRepository.save(profile);

        // Publish event asynchronously to Kafka so HTTP upload returns in <50ms while AI parsing runs off-thread.
        try {
            Map<String, Object> payload = Map.of(
                    "messageId", UUID.randomUUID().toString(),
                    "candidateId", profile.getId().toString(),
                    "userId", userId.toString(),
                    "fileKey", fileKey,
                    "originalFilename", originalFilename
            );
            String json = objectMapper.writeValueAsString(payload);
            var future = kafkaTemplate.send(resumeUploadedTopic, profile.getId().toString(), json);
            if (future != null) {
                future.whenComplete((res, ex) -> {
                    if (ex != null) {
                        log.error("Async Kafka send failed for candidate.resume.uploaded candidateId={}: {}", profile.getId(), ex.getMessage());
                    }
                });
            }
            log.info("Emitted candidate.resume.uploaded event for candidateId={}", profile.getId());
        } catch (Exception e) {
            log.error("Failed to emit candidate.resume.uploaded event: {}", e.getMessage());
        }
    }

    /**
     * Async Kafka consumer: AI Service emits `ai.resume.parsed` when LLM finishes extracting skills.
     * We update candidate profile automatically!
     */
    @KafkaListener(topics = "${kafka.topics.ai-resume-parsed:ai.resume.parsed}", groupId = "candidate-service-group")
    @Transactional
    public void handleAiResumeParsed(String message) {
        log.info("Received ai.resume.parsed event: {}", message);
        try {
            JsonNode root = objectMapper.readTree(message);
            if (!root.has("candidateId") || root.get("candidateId").asText("").isBlank()) {
                return;
            }
            UUID candidateId = UUID.fromString(root.get("candidateId").asText());

            Optional<CandidateProfile> optProfile = profileRepository.findById(candidateId);
            if (optProfile.isEmpty()) {
                log.warn("Candidate profile not found for id={}", candidateId);
                return;
            }

            CandidateProfile profile = optProfile.get();

            if (root.has("headline") && !root.get("headline").isNull()) {
                // Clamp to VARCHAR(200) column bound so verbose LLM headlines never cause DataIntegrityViolation loops.
                String headline = root.get("headline").asText();
                profile.setHeadline(headline.length() > 200 ? headline.substring(0, 200) : headline);
            }
            if (root.has("summary") && !root.get("summary").isNull()) {
                profile.setSummary(root.get("summary").asText());
            }
            if (root.has("experienceYears") && !root.get("experienceYears").isNull()) {
                profile.setExperienceYears(Math.max(0, root.get("experienceYears").asInt()));
            }
            if (root.has("skills") && root.get("skills").isArray()) {
                List<String> skills = new ArrayList<>();
                root.get("skills").forEach(node -> skills.add(node.asText()));
                profile.setSkills(String.join(",", skills));
            }

            profileRepository.save(profile);
            publishProfileUpdated(mapToResponse(profile));
            log.info("Successfully enriched candidate profile {} with AI-parsed resume data", candidateId);

        } catch (Exception e) {
            log.error("Failed to process ai.resume.parsed message: {}", e.getMessage(), e);
        }
    }

    private void publishProfileUpdated(CandidateProfileResponse response) {
        if (profileUpdatedTopic == null || profileUpdatedTopic.isBlank()) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(response);
            var future = kafkaTemplate.send(profileUpdatedTopic, response.id().toString(), json);
            if (future != null) {
                future.whenComplete((res, ex) -> {
                    if (ex != null) {
                        log.error("Async Kafka send failed for candidate.profile.updated id={}: {}", response.id(), ex.getMessage());
                    }
                });
            }
        } catch (Exception e) {
            log.error("Failed to publish candidate.profile.updated event: {}", e.getMessage());
        }
    }

    private CandidateProfileResponse mapToResponse(CandidateProfile p) {
        List<String> skills = (p.getSkills() != null && !p.getSkills().isBlank())
                ? Arrays.asList(p.getSkills().split(","))
                : Collections.emptyList();

        List<String> locations = (p.getPreferredLocations() != null && !p.getPreferredLocations().isBlank())
                ? Arrays.asList(p.getPreferredLocations().split(","))
                : Collections.emptyList();

        List<CandidateProfileResponse.WorkExperienceResponse> exps = p.getExperiences().stream()
                .map(e -> new CandidateProfileResponse.WorkExperienceResponse(
                        e.getId(), e.getCompany(), e.getTitle(), e.getDescription(),
                        e.getStartDate(), e.getEndDate(), e.isCurrent()
                )).toList();

        return new CandidateProfileResponse(
                p.getId(), p.getUserId(), p.getEmail(), p.getFirstName(), p.getLastName(),
                p.getPhone(), p.getHeadline(), p.getSummary(), skills, p.getExperienceYears(),
                p.getCurrentLocation(), locations, p.isOpenToRelocation(), p.getLinkedinUrl(),
                p.getGithubUrl(), p.getResumeFileKey(), p.getProfileVisibility(), exps,
                p.getCreatedAt(), p.getUpdatedAt()
        );
    }
}
