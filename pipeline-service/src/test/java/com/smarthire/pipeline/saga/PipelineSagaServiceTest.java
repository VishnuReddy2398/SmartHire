package com.smarthire.pipeline.saga;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.pipeline.dto.ApplicationResponse;
import com.smarthire.pipeline.dto.ApplyRequest;
import com.smarthire.pipeline.entity.Application;
import com.smarthire.pipeline.entity.ApplicationStatus;
import com.smarthire.pipeline.entity.InboxEvent;
import com.smarthire.pipeline.repository.ApplicationEventRepository;
import com.smarthire.pipeline.repository.ApplicationRepository;
import com.smarthire.pipeline.repository.InboxEventRepository;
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

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PipelineSagaServiceTest {

    @Mock
    private ApplicationRepository applicationRepository;

    @Mock
    private ApplicationEventRepository eventRepository;

    @Mock
    private InboxEventRepository inboxRepository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private PipelineSagaService sagaService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(sagaService, "applicationCreatedTopic", "application.created");
        ReflectionTestUtils.setField(sagaService, "applicationShortlistedTopic", "application.shortlisted");
        ReflectionTestUtils.setField(sagaService, "applicationRejectedTopic", "application.rejected");
        ReflectionTestUtils.setField(sagaService, "applicationHiredTopic", "application.hired");
    }

    @Test
    @DisplayName("Should submit application and publish application.created Kafka event")
    void testApplySuccess() {
        UUID jobId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();

        when(applicationRepository.existsByJobIdAndCandidateId(jobId, candidateId)).thenReturn(false);

        UUID generatedAppId = UUID.randomUUID();
        when(applicationRepository.save(any(Application.class))).thenAnswer(i -> {
            Application a = i.getArgument(0);
            a.setId(generatedAppId);
            return a;
        });

        ApplicationResponse response = sagaService.applyForJob(new ApplyRequest(jobId, companyId), candidateId);

        assertNotNull(response);
        assertEquals(ApplicationStatus.APPLIED, response.status());
        verify(eventRepository, times(1)).save(any());
        verify(kafkaTemplate, times(1)).send(eq("application.created"), eq(generatedAppId.toString()), anyString());
    }

    @Test
    @DisplayName("Should prevent candidate from submitting duplicate applications for the same job")
    void testPreventDuplicateApplication() {
        UUID jobId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();

        when(applicationRepository.existsByJobIdAndCandidateId(jobId, candidateId)).thenReturn(true);

        assertThrows(IllegalArgumentException.class,
                () -> sagaService.applyForJob(new ApplyRequest(jobId, companyId), candidateId));
        verify(applicationRepository, never()).save(any());
        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Saga Decision: Auto-advance to SHORTLISTED when AI match score >= 75")
    void testAutoShortlistOnHighAiScore() throws Exception {
        UUID appId = UUID.randomUUID();
        Application app = Application.builder()
                .id(appId)
                .jobId(UUID.randomUUID())
                .candidateId(UUID.randomUUID())
                .companyId(UUID.randomUUID())
                .status(ApplicationStatus.APPLIED)
                .build();

        String message = """
                {
                    "messageId": "msg-12345",
                    "applicationId": "%s",
                    "score": 88,
                    "reason": "Exceptional fit with core Kafka and Spring Boot requirements"
                }
                """.formatted(appId);

        when(inboxRepository.existsByMessageId("msg-12345")).thenReturn(false);
        when(applicationRepository.findById(appId)).thenReturn(Optional.of(app));
        when(applicationRepository.save(any(Application.class))).thenAnswer(i -> i.getArgument(0));

        sagaService.handleAiMatchCompleted(message);

        // Verify state advanced to SHORTLISTED
        assertEquals(ApplicationStatus.SHORTLISTED, app.getStatus());
        assertEquals(88, app.getAiMatchScore());

        // Verify inbox deduplication record was persisted
        verify(inboxRepository, times(1)).save(any(InboxEvent.class));
        // Verify application.shortlisted event was emitted
        verify(kafkaTemplate, times(1)).send(eq("application.shortlisted"), anyString(), anyString());
    }

    @Test
    @DisplayName("Inbox Idempotency: Skip processing duplicate AI match event")
    void testInboxDeduplicationSkipsDuplicateEvent() {
        String message = """
                {
                    "messageId": "already-processed-msg-id",
                    "applicationId": "%s",
                    "score": 90
                }
                """.formatted(UUID.randomUUID());

        when(inboxRepository.existsByMessageId("already-processed-msg-id")).thenReturn(true);

        sagaService.handleAiMatchCompleted(message);

        // Verify no application lookups or state transitions occurred
        verify(applicationRepository, never()).findById(any());
        verify(applicationRepository, never()).save(any());
    }

    @Test
    @DisplayName("State Machine: Enforce illegal status transition rejection")
    void testIllegalStatusTransition() {
        UUID appId = UUID.randomUUID();
        Application app = Application.builder()
                .id(appId)
                .status(ApplicationStatus.APPLIED)
                .build();

        when(applicationRepository.findById(appId)).thenReturn(Optional.of(app));

        // Attempting to jump directly from APPLIED to OFFER_ACCEPTED should be rejected
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> sagaService.transitionStatus(appId, ApplicationStatus.OFFER_ACCEPTED, "Skipped interviews", "RECRUITER"));

        assertTrue(ex.getMessage().contains("Invalid status transition"));
        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("State Machine: Allow valid sequence from APPLIED to SCREENING")
    void testValidStatusTransition() {
        UUID appId = UUID.randomUUID();
        Application app = Application.builder()
                .id(appId)
                .jobId(UUID.randomUUID())
                .candidateId(UUID.randomUUID())
                .companyId(UUID.randomUUID())
                .status(ApplicationStatus.APPLIED)
                .build();

        when(applicationRepository.findById(appId)).thenReturn(Optional.of(app));
        when(applicationRepository.save(any(Application.class))).thenAnswer(i -> i.getArgument(0));

        ApplicationResponse res = sagaService.transitionStatus(appId, ApplicationStatus.SCREENING, "Initial review", "RECRUITER");

        assertEquals(ApplicationStatus.SCREENING, res.status());
        verify(eventRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("Saga Decision: Auto-advance to SCREENING when AI match score < 75")
    void testAutoScreeningOnLowAiScore() {
        UUID appId = UUID.randomUUID();
        Application app = Application.builder()
                .id(appId)
                .jobId(UUID.randomUUID())
                .candidateId(UUID.randomUUID())
                .companyId(UUID.randomUUID())
                .status(ApplicationStatus.APPLIED)
                .build();

        String message = """
                {
                    "messageId": "msg-low-score-001",
                    "applicationId": "%s",
                    "score": 62,
                    "reason": "Moderate fit, recruiter manual review advised"
                }
                """.formatted(appId);

        when(inboxRepository.existsByMessageId("msg-low-score-001")).thenReturn(false);
        when(applicationRepository.findById(appId)).thenReturn(Optional.of(app));
        when(applicationRepository.save(any(Application.class))).thenAnswer(i -> i.getArgument(0));

        sagaService.handleAiMatchCompleted(message);

        assertEquals(ApplicationStatus.SCREENING, app.getStatus());
        assertEquals(62, app.getAiMatchScore());
        verify(inboxRepository, times(1)).save(any(InboxEvent.class));
    }

    @Test
    @DisplayName("Status Transition: Emit application.rejected Kafka event when rejected")
    void testTransitionToRejectedPublishesEvent() {
        UUID appId = UUID.randomUUID();
        Application app = Application.builder()
                .id(appId)
                .status(ApplicationStatus.SCREENING)
                .build();

        when(applicationRepository.findById(appId)).thenReturn(Optional.of(app));
        when(applicationRepository.save(any(Application.class))).thenAnswer(i -> i.getArgument(0));

        ApplicationResponse res = sagaService.transitionStatus(appId, ApplicationStatus.REJECTED, "Skill mismatch", "RECRUITER");

        assertEquals(ApplicationStatus.REJECTED, res.status());
        verify(kafkaTemplate, times(1)).send(eq("application.rejected"), eq(appId.toString()), anyString());
    }

    @Test
    @DisplayName("Status Transition: Emit application.hired Kafka event when offer accepted")
    void testTransitionToOfferAcceptedPublishesHiredEvent() {
        UUID appId = UUID.randomUUID();
        Application app = Application.builder()
                .id(appId)
                .jobId(UUID.randomUUID())
                .candidateId(UUID.randomUUID())
                .status(ApplicationStatus.OFFER_EXTENDED)
                .build();

        when(applicationRepository.findById(appId)).thenReturn(Optional.of(app));
        when(applicationRepository.save(any(Application.class))).thenAnswer(i -> i.getArgument(0));

        ApplicationResponse res = sagaService.transitionStatus(appId, ApplicationStatus.OFFER_ACCEPTED, "Candidate signed offer", "CANDIDATE");

        assertEquals(ApplicationStatus.OFFER_ACCEPTED, res.status());
        verify(kafkaTemplate, times(1)).send(eq("application.hired"), eq(appId.toString()), anyString());
    }

    @Test
    @DisplayName("RBAC Security: Block candidate from shortlisting themselves")
    void testCandidateCannotShortlistSelf() {
        UUID appId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        Application app = Application.builder()
                .id(appId)
                .candidateId(candidateId)
                .companyId(UUID.randomUUID())
                .status(ApplicationStatus.APPLIED)
                .build();

        when(applicationRepository.findById(appId)).thenReturn(Optional.of(app));

        assertThrows(SecurityException.class, () ->
                sagaService.transitionStatus(appId, ApplicationStatus.SHORTLISTED, "Self promote", "CANDIDATE", candidateId));
        verify(applicationRepository, never()).save(any());
    }

    @Test
    @DisplayName("RBAC Security: Block recruiter from modifying another company's application")
    void testRecruiterCannotTransitionUnownedCompanyApp() {
        UUID appId = UUID.randomUUID();
        UUID ownerCompany = UUID.randomUUID();
        UUID otherRecruiter = UUID.randomUUID();
        Application app = Application.builder()
                .id(appId)
                .candidateId(UUID.randomUUID())
                .companyId(ownerCompany)
                .status(ApplicationStatus.APPLIED)
                .build();

        when(applicationRepository.findById(appId)).thenReturn(Optional.of(app));

        assertThrows(SecurityException.class, () ->
                sagaService.transitionStatus(appId, ApplicationStatus.REJECTED, "Hack", "RECRUITER", otherRecruiter));
    }

    @Test
    @DisplayName("RBAC Security: Allow candidate to withdraw own application")
    void testCandidateWithdrawSuccess() {
        UUID appId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        Application app = Application.builder()
                .id(appId)
                .candidateId(candidateId)
                .companyId(UUID.randomUUID())
                .status(ApplicationStatus.APPLIED)
                .build();

        when(applicationRepository.findById(appId)).thenReturn(Optional.of(app));
        when(applicationRepository.save(any(Application.class))).thenAnswer(i -> i.getArgument(0));

        ApplicationResponse res = sagaService.transitionStatus(appId, ApplicationStatus.WITHDRAWN, "Accepted elsewhere", "CANDIDATE", candidateId);
        assertEquals(ApplicationStatus.WITHDRAWN, res.status());
    }

    @Test
    @DisplayName("Audit History: Allow owner/recruiter/admin and block unauthorized stranger")
    void testGetApplicationHistoryOwnership() {
        UUID appId = UUID.randomUUID();
        UUID candId = UUID.randomUUID();
        UUID compId = UUID.randomUUID();
        UUID strangerId = UUID.randomUUID();
        Application app = Application.builder().id(appId).candidateId(candId).companyId(compId).build();

        when(applicationRepository.findById(appId)).thenReturn(Optional.of(app));
        when(eventRepository.findByApplicationIdOrderByCreatedAtAsc(appId)).thenReturn(java.util.List.of());

        assertNotNull(sagaService.getApplicationHistory(appId, candId, "CANDIDATE"));
        assertNotNull(sagaService.getApplicationHistory(appId, compId, "RECRUITER"));
        assertNotNull(sagaService.getApplicationHistory(appId, strangerId, "ADMIN"));
        assertThrows(SecurityException.class, () -> sagaService.getApplicationHistory(appId, strangerId, "CANDIDATE"));
    }

    @Test
    @DisplayName("Concurrency: Concurrent duplicate InboxEvent constraint violation is absorbed safely")
    void testConcurrentDuplicateInboxConstraint() {
        UUID appId = UUID.randomUUID();
        String message = """
                {
                    "applicationId": "%s",
                    "score": 80
                }
                """.formatted(appId);

        when(inboxRepository.existsByMessageId(anyString())).thenReturn(false);
        when(inboxRepository.save(any(InboxEvent.class)))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException("duplicate"));

        assertDoesNotThrow(() -> sagaService.handleAiMatchCompleted(message));
        verify(applicationRepository, never()).findById(any());
    }

    @Test
    @DisplayName("CR-011: Persist OutboxEvent with candidateEmail when OutboxEventRepository is wired")
    void testApplyPersistsOutboxEventAndEmail() {
        UUID jobId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        com.smarthire.pipeline.repository.OutboxEventRepository outboxRepo = mock(com.smarthire.pipeline.repository.OutboxEventRepository.class);
        PipelineSagaService outboxSaga = new PipelineSagaService(
                applicationRepository, eventRepository, inboxRepository, kafkaTemplate, objectMapper);
        ReflectionTestUtils.setField(outboxSaga, "outboxEventRepository", outboxRepo);
        ReflectionTestUtils.setField(outboxSaga, "applicationCreatedTopic", "application.created");

        when(applicationRepository.existsByJobIdAndCandidateId(jobId, candidateId)).thenReturn(false);
        when(applicationRepository.save(any(Application.class))).thenAnswer(i -> {
            Application a = i.getArgument(0);
            a.setId(UUID.randomUUID());
            return a;
        });

        ApplicationResponse res = outboxSaga.applyForJob(new ApplyRequest(jobId, companyId), candidateId, "ada@dev.io");
        assertEquals(ApplicationStatus.APPLIED, res.status());
        verify(outboxRepo, times(1)).save(argThat(e ->
                "application.created".equals(e.getTopic()) && e.getPayload().contains("ada@dev.io") && !e.isPublished()));
        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
    }
}
