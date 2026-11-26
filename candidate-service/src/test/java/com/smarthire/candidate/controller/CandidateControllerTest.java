package com.smarthire.candidate.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.candidate.dto.CandidateProfileRequest;
import com.smarthire.candidate.dto.CandidateProfileResponse;
import com.smarthire.candidate.entity.ProfileVisibility;
import com.smarthire.candidate.exception.GlobalExceptionHandler;
import com.smarthire.candidate.service.CandidateService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class CandidateControllerTest {

    private MockMvc mockMvc;

    @Mock
    private CandidateService candidateService;

    @InjectMocks
    private CandidateController candidateController;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(candidateController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/candidates/profile should save profile and return 200 OK")
    void testSaveProfileSuccess() throws Exception {
        UUID userId = UUID.randomUUID();
        CandidateProfileRequest req = new CandidateProfileRequest(
                "Vishnu", "Reddy", "+4912345", "Lead Engineer", "Summary text",
                List.of("Java", "Spring"), 5, "Berlin", List.of("Berlin"),
                true, "https://linkedin.com", "https://github.com",
                ProfileVisibility.PUBLIC, List.of()
        );

        CandidateProfileResponse resp = new CandidateProfileResponse(
                UUID.randomUUID(), userId, "candidate@test.com", "Vishnu", "Reddy",
                "+4912345", "Lead Engineer", "Summary text", List.of("Java", "Spring"),
                5, "Berlin", List.of("Berlin"), true, "https://linkedin.com",
                "https://github.com", null, ProfileVisibility.PUBLIC, List.of(),
                Instant.now(), Instant.now()
        );

        when(candidateService.createOrUpdateProfile(any(), eq(userId), any())).thenReturn(resp);

        mockMvc.perform(post("/api/candidates/profile")
                        .header("X-User-Id", userId.toString())
                        .header("X-User-Email", "candidate@test.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Vishnu"))
                .andExpect(jsonPath("$.headline").value("Lead Engineer"));
    }

    @Test
    @DisplayName("GET /api/candidates/profile should return current user profile")
    void testGetMyProfile() throws Exception {
        UUID userId = UUID.randomUUID();
        CandidateProfileResponse resp = new CandidateProfileResponse(
                UUID.randomUUID(), userId, "candidate@test.com", "Vishnu", "Reddy",
                "+4912345", "Engineer", "Summary", List.of("Java"),
                5, "Berlin", List.of(), true, null, null, null,
                ProfileVisibility.PUBLIC, List.of(), Instant.now(), Instant.now()
        );

        when(candidateService.getProfileByUserId(userId)).thenReturn(resp);

        mockMvc.perform(get("/api/candidates/profile")
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("candidate@test.com"));
    }

    @Test
    @DisplayName("POST /api/candidates/resume/upload should accept valid PDF and return PROCESSING")
    void testUploadResumeSuccess() throws Exception {
        UUID userId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "my_resume.pdf",
                "application/pdf",
                "%PDF-1.4 Mock resume content for testing".getBytes()
        );

        doNothing().when(candidateService).recordResumeUploaded(eq(userId), anyString(), anyString());

        mockMvc.perform(multipart("/api/candidates/resume/upload")
                        .file(file)
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.message").value(containsString("AI processing queued")));
    }

    @Test
    @DisplayName("POST /api/candidates/resume/upload should reject unsupported file format")
    void testUploadResumeUnsupportedExtension() throws Exception {
        UUID userId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "script.sh",
                "text/plain",
                "echo 'bad'".getBytes()
        );

        mockMvc.perform(multipart("/api/candidates/resume/upload")
                        .file(file)
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Only PDF, DOCX, and DOC resume formats are supported"));

        verify(candidateService, never()).recordResumeUploaded(any(), any(), any());
    }

    @Test
    @DisplayName("POST /api/candidates/resume/upload should reject empty file")
    void testUploadResumeEmptyFile() throws Exception {
        UUID userId = UUID.randomUUID();
        MockMultipartFile emptyFile = new MockMultipartFile(
                "file",
                "empty.pdf",
                "application/pdf",
                new byte[0]
        );

        mockMvc.perform(multipart("/api/candidates/resume/upload")
                        .file(emptyFile)
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("File is empty"));
    }

    @Test
    @DisplayName("GET /api/candidates/{id} should return 403 Forbidden when accessing PRIVATE profile without permission")
    void testGetProfileByIdForbidden() throws Exception {
        UUID profileId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();

        when(candidateService.getProfileById(profileId, requesterId, "CANDIDATE"))
                .thenThrow(new SecurityException("This candidate profile is private"));

        mockMvc.perform(get("/api/candidates/" + profileId)
                        .header("X-User-Id", requesterId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @DisplayName("Hardening: Reject executable script disguised as .pdf via magic-bytes check")
    void testUploadResumeSpoofedSignatureRejected() throws Exception {
        UUID userId = UUID.randomUUID();
        MockMultipartFile spoofedPdf = new MockMultipartFile(
                "file",
                "exploit.pdf",
                "application/pdf",
                "#!/bin/bash\nrm -rf /".getBytes()
        );

        mockMvc.perform(multipart("/api/candidates/resume/upload")
                        .file(spoofedPdf)
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("File content does not match declared document signature"));

        verify(candidateService, never()).recordResumeUploaded(any(), any(), any());
    }

    @Test
    @DisplayName("Hardening: Accept valid DOCX ZIP magic bytes (PK\\x03\\x04)")
    void testUploadValidDocxSignature() throws Exception {
        UUID userId = UUID.randomUUID();
        byte[] docxBytes = new byte[]{0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00};
        MockMultipartFile docx = new MockMultipartFile(
                "file",
                "cv.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                docxBytes
        );

        doNothing().when(candidateService).recordResumeUploaded(eq(userId), anyString(), anyString());

        mockMvc.perform(multipart("/api/candidates/resume/upload")
                        .file(docx)
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"));
    }

    @Test
    @DisplayName("Hardening: Accept valid DOC OLE2 magic bytes")
    void testUploadValidDocSignature() throws Exception {
        UUID userId = UUID.randomUUID();
        byte[] docBytes = new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, 0x00, 0x00};
        MockMultipartFile doc = new MockMultipartFile(
                "file",
                "cv.doc",
                "application/msword",
                docBytes
        );

        doNothing().when(candidateService).recordResumeUploaded(eq(userId), anyString(), anyString());

        mockMvc.perform(multipart("/api/candidates/resume/upload")
                        .file(doc)
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"));
    }

    @Test
    @DisplayName("Scalability: Roll back physical upload file if recordResumeUploaded fails")
    void testUploadResumeCleansUpOrphanFileOnFailure() throws Exception {
        UUID userId = UUID.randomUUID();
        byte[] pdfBytes = "%PDF-1.4\nhello".getBytes();
        MockMultipartFile pdf = new MockMultipartFile("file", "cv.pdf", "application/pdf", pdfBytes);

        doThrow(new com.smarthire.candidate.exception.ResourceNotFoundException("Profile not found"))
                .when(candidateService).recordResumeUploaded(eq(userId), anyString(), anyString());

        org.mockito.ArgumentCaptor<String> pathCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        mockMvc.perform(multipart("/api/candidates/resume/upload")
                        .file(pdf)
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isNotFound());

        verify(candidateService).recordResumeUploaded(eq(userId), pathCaptor.capture(), eq("cv.pdf"));
        String storedKey = pathCaptor.getValue();
        org.junit.jupiter.api.Assertions.assertTrue(storedKey.startsWith("resumes/"));
        org.junit.jupiter.api.Assertions.assertFalse(java.nio.file.Files.exists(
                java.nio.file.Path.of(System.getProperty("java.io.tmpdir"), "smarthire-uploads", storedKey)));
    }

    @Test
    @DisplayName("CR-001/CR-010: GET /by-user/{userId} allows owner/recruiter and blocks unrelated candidate")
    void testGetProfileByUserIdAuthorization() throws Exception {
        UUID targetUserId = UUID.randomUUID();
        UUID recruiterId = UUID.randomUUID();
        UUID otherCandidateId = UUID.randomUUID();
        CandidateProfileResponse resp = new CandidateProfileResponse(
                UUID.randomUUID(), targetUserId, "c@test.com", "Ada", "Lovelace",
                null, "Staff Engineer", "Math", List.of("Java"),
                5, "London", List.of(), true, null, null, null,
                ProfileVisibility.RECRUITER_ONLY, List.of(), Instant.now(), Instant.now()
        );
        when(candidateService.getProfileByUserId(targetUserId)).thenReturn(resp);

        mockMvc.perform(get("/api/candidates/by-user/" + targetUserId)
                        .header("X-User-Id", recruiterId.toString())
                        .header("X-User-Role", "RECRUITER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Ada"));

        mockMvc.perform(get("/api/candidates/by-user/" + targetUserId)
                        .header("X-User-Id", otherCandidateId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isForbidden());
    }
}
