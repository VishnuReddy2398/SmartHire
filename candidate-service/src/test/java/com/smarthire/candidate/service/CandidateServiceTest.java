package com.smarthire.candidate.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.candidate.dto.CandidateProfileRequest;
import com.smarthire.candidate.dto.CandidateProfileResponse;
import com.smarthire.candidate.entity.CandidateProfile;
import com.smarthire.candidate.entity.ProfileVisibility;
import com.smarthire.candidate.entity.WorkExperience;
import com.smarthire.candidate.repository.CandidateProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CandidateServiceTest {

    @Mock
    private CandidateProfileRepository profileRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private CandidateService candidateService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(candidateService, "resumeUploadedTopic", "candidate.resume.uploaded");
    }

    @Test
    @DisplayName("Should create new profile when user does not have an existing profile")
    void testCreateNewProfile() {
        UUID userId = UUID.randomUUID();
        String email = "candidate@example.com";

        CandidateProfileRequest req = new CandidateProfileRequest(
                "Vishnu",
                "Reddy",
                "+491512345678",
                "Senior Java Engineer",
                "Experienced with Spring Boot, Kafka, and Microservices",
                List.of("Java", "Spring Boot", "Kafka"),
                5,
                "Berlin",
                List.of("Berlin", "Munich"),
                true,
                "https://linkedin.com/in/vishnureddy",
                "https://github.com/vishnureddy",
                ProfileVisibility.PUBLIC,
                List.of(new CandidateProfileRequest.WorkExperienceDto(
                        "Tech Corp", "Software Engineer", "Backend systems",
                        LocalDate.of(2021, 1, 1), null, true
                ))
        );

        when(profileRepository.findByUserId(userId)).thenReturn(Optional.empty());

        UUID generatedId = UUID.randomUUID();
        when(profileRepository.save(any(CandidateProfile.class))).thenAnswer(inv -> {
            CandidateProfile p = inv.getArgument(0);
            p.setId(generatedId);
            return p;
        });

        CandidateProfileResponse response = candidateService.createOrUpdateProfile(req, userId, email);

        assertNotNull(response);
        assertEquals(generatedId, response.id());
        assertEquals("Vishnu", response.firstName());
        assertEquals("Senior Java Engineer", response.headline());
        assertEquals(3, response.skills().size());
        assertEquals(1, response.experiences().size());
        verify(profileRepository, times(1)).save(any(CandidateProfile.class));
    }

    @Test
    @DisplayName("Should update existing profile when candidate already has one in database")
    void testUpdateExistingProfile() {
        UUID userId = UUID.randomUUID();
        CandidateProfile existing = CandidateProfile.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .email("old@example.com")
                .firstName("Old")
                .lastName("Name")
                .experiences(new java.util.ArrayList<>())
                .build();

        when(profileRepository.findByUserId(userId)).thenReturn(Optional.of(existing));
        when(profileRepository.save(any(CandidateProfile.class))).thenAnswer(i -> i.getArgument(0));

        CandidateProfileRequest updateReq = new CandidateProfileRequest(
                "UpdatedFirst",
                "UpdatedLast",
                "+4912345",
                "Principal Architect",
                "Updated Summary",
                List.of("Kafka", "Kubernetes", "AWS"),
                10,
                "Munich",
                List.of("Munich"),
                false,
                "https://linkedin.com",
                "https://github.com",
                ProfileVisibility.RECRUITER_ONLY,
                List.of()
        );

        CandidateProfileResponse updated = candidateService.createOrUpdateProfile(updateReq, userId, "old@example.com");

        assertNotNull(updated);
        assertEquals("UpdatedFirst", updated.firstName());
        assertEquals("Principal Architect", updated.headline());
        assertEquals(3, updated.skills().size());
        verify(profileRepository, times(1)).save(existing);
    }

    @Test
    @DisplayName("Should find profile by userId successfully")
    void testGetProfileByUserIdSuccess() {
        UUID userId = UUID.randomUUID();
        CandidateProfile profile = CandidateProfile.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .email("test@example.com")
                .firstName("John")
                .lastName("Doe")
                .skills("Java,Kafka")
                .build();

        when(profileRepository.findByUserId(userId)).thenReturn(Optional.of(profile));

        CandidateProfileResponse response = candidateService.getProfileByUserId(userId);

        assertNotNull(response);
        assertEquals("John", response.firstName());
        assertEquals(2, response.skills().size());
    }

    @Test
    @DisplayName("Should throw IllegalArgumentException when profile not found")
    void testGetProfileNotFound() {
        UUID userId = UUID.randomUUID();
        when(profileRepository.findByUserId(userId)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> candidateService.getProfileByUserId(userId));
    }

    @Test
    @DisplayName("Should record uploaded resume and dispatch Kafka event for AI parsing")
    void testRecordResumeUploaded() {
        UUID userId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        CandidateProfile profile = CandidateProfile.builder()
                .id(candidateId)
                .userId(userId)
                .email("test@example.com")
                .build();

        when(profileRepository.findByUserId(userId)).thenReturn(Optional.of(profile));
        when(profileRepository.save(any(CandidateProfile.class))).thenAnswer(inv -> inv.getArgument(0));
        when(kafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn(java.util.concurrent.CompletableFuture.failedFuture(new RuntimeException("broker down")));

        candidateService.recordResumeUploaded(userId, "s3://resumes/resume.pdf", "resume.pdf");

        assertEquals("s3://resumes/resume.pdf", profile.getResumeFileKey());
        verify(kafkaTemplate, times(1)).send(eq("candidate.resume.uploaded"), eq(candidateId.toString()), anyString());
    }

    @Test
    @DisplayName("Should enrich profile automatically upon receiving ai.resume.parsed Kafka message")
    void testHandleAiResumeParsed() {
        UUID candidateId = UUID.randomUUID();
        CandidateProfile profile = CandidateProfile.builder()
                .id(candidateId)
                .userId(UUID.randomUUID())
                .email("test@example.com")
                .build();

        when(profileRepository.findById(candidateId)).thenReturn(Optional.of(profile));
        when(profileRepository.save(any(CandidateProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        String message = """
                {
                    "candidateId": "%s",
                    "headline": "Lead Java Cloud Architect",
                    "summary": "Specialized in event-driven distributed architectures",
                    "experienceYears": 8,
                    "skills": ["Java", "Spring Cloud", "Kafka", "Elasticsearch"]
                }
                """.formatted(candidateId);

        candidateService.handleAiResumeParsed(message);

        assertEquals("Lead Java Cloud Architect", profile.getHeadline());
        assertEquals(8, profile.getExperienceYears());
        assertTrue(profile.getSkills().contains("Spring Cloud"));
        verify(profileRepository, times(1)).save(profile);
    }

    @Test
    @DisplayName("Privacy: Block unauthorized user from accessing PRIVATE candidate profile")
    void testGetPrivateProfileForbidden() {
        UUID ownerId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        UUID profileId = UUID.randomUUID();

        CandidateProfile privateProfile = CandidateProfile.builder()
                .id(profileId)
                .userId(ownerId)
                .email("private@test.com")
                .firstName("Secret")
                .lastName("User")
                .profileVisibility(ProfileVisibility.PRIVATE)
                .experiences(new java.util.ArrayList<>())
                .build();

        when(profileRepository.findById(profileId)).thenReturn(Optional.of(privateProfile));

        assertThrows(SecurityException.class, () -> candidateService.getProfileById(profileId, strangerId, "RECRUITER"));
        assertDoesNotThrow(() -> candidateService.getProfileById(profileId, ownerId, "CANDIDATE"));
    }

    @Test
    @DisplayName("Hardening: Clamp overlong AI headline (>200 chars) and negative years on ai.resume.parsed")
    void testHandleAiResumeParsedBounds() {
        UUID candidateId = UUID.randomUUID();
        CandidateProfile profile = CandidateProfile.builder().id(candidateId).userId(UUID.randomUUID()).build();
        when(profileRepository.findById(candidateId)).thenReturn(Optional.of(profile));
        when(profileRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        String longHeadline = "H".repeat(260);
        String msg = """
                {
                  "candidateId": "%s",
                  "headline": "%s",
                  "experienceYears": -3
                }
                """.formatted(candidateId, longHeadline);

        candidateService.handleAiResumeParsed(msg);

        assertEquals(200, profile.getHeadline().length());
        assertEquals(0, profile.getExperienceYears());
    }

    @Test
    @DisplayName("CQRS Sync: Publish candidate.profile.updated and enforce RECRUITER_ONLY visibility")
    void testProfileUpdatedEventAndVisibility() {
        UUID ownerId = UUID.randomUUID();
        UUID profileId = UUID.randomUUID();
        CandidateProfile profile = CandidateProfile.builder()
                .id(profileId)
                .userId(ownerId)
                .email("c@test.com")
                .firstName("Dev")
                .lastName("One")
                .skills("Java,Kafka")
                .profileVisibility(ProfileVisibility.RECRUITER_ONLY)
                .experiences(new java.util.ArrayList<>())
                .build();

        when(profileRepository.findByUserId(ownerId)).thenReturn(Optional.of(profile));
        when(profileRepository.save(any())).thenReturn(profile);

        ReflectionTestUtils.setField(candidateService, "profileUpdatedTopic", "candidate.profile.updated");
        CandidateProfileRequest req = new CandidateProfileRequest(
                "Dev", "One", null, "Backend", "Bio", List.of("Java", "Kafka"),
                4, "Berlin", List.of("Berlin"), true, null, null, ProfileVisibility.RECRUITER_ONLY, List.of());
        candidateService.createOrUpdateProfile(req, ownerId, "c@test.com");
        verify(kafkaTemplate, times(1)).send(eq("candidate.profile.updated"), eq(profileId.toString()), anyString());

        when(profileRepository.findById(profileId)).thenReturn(Optional.of(profile));
        assertThrows(SecurityException.class, () -> candidateService.getProfileById(profileId, UUID.randomUUID(), "CANDIDATE"));
        assertDoesNotThrow(() -> candidateService.getProfileById(profileId, UUID.randomUUID(), "RECRUITER"));
    }
}
