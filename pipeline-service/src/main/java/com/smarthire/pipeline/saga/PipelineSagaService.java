package com.smarthire.pipeline.saga;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.pipeline.dto.ApplicationResponse;
import com.smarthire.pipeline.dto.ApplyRequest;
import com.smarthire.pipeline.entity.*;
import com.smarthire.pipeline.repository.ApplicationEventRepository;
import com.smarthire.pipeline.repository.ApplicationRepository;
import com.smarthire.pipeline.repository.InboxEventRepository;
import com.smarthire.pipeline.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: SAGA ORCHESTRATION & INBOX IDEMPOTENCY
 * ====================================================================================
 * 
 * 1. SAGA ORCHESTRATOR PATTERN:
 *    - Purpose: Manages long-running distributed recruitment transactions spanning
 *      multiple microservices (Candidate Service -> AI Service -> Pipeline Service -> Notification Service).
 *    - Coordination: Coordinates multi-step state transitions without distributed 2-Phase Commit (2PC) locks.
 *    - State Machine Guard: Enforces deterministic forward progression (APPLIED -> SCREENING -> 
 *      SHORTLISTED -> INTERVIEW_SCHEDULED -> INTERVIEW_COMPLETED -> OFFER_EXTENDED -> OFFER_ACCEPTED).
 *      Disallows illegal stage jumps or reviving finalized/rejected applications.
 * 
 * 2. INBOX DEDUPLICATION PATTERN (IDEMPOTENT CONSUMER):
 *    - Purpose: Kafka guarantees At-Least-Once delivery, meaning network retries or consumer group
 *      rebalances can cause identical messages to be received multiple times.
 *    - Mechanism: When consuming `ai.match.completed`, checks the `inbox_events` table for `messageId`.
 *      If the messageId already exists, the event is immediately discarded as a duplicate.
 *      If new, the event is atomically inserted into `inbox_events` alongside the application update.
 * 
 * 3. EVENT-SOURCED AUDIT TIMELINE:
 *    - Every status transition creates an immutable `ApplicationEvent` record detailing fromStatus,
 *      toStatus, actor (RECRUITER / AI_SYSTEM / CANDIDATE), and reason.
 * ====================================================================================
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PipelineSagaService {

    private final ApplicationRepository applicationRepository;
    private final ApplicationEventRepository eventRepository;
    private final InboxEventRepository inboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private OutboxEventRepository outboxEventRepository;

    // Strict State Machine transitions to prevent unauthorized stage jumps
    private static final Map<ApplicationStatus, java.util.Set<ApplicationStatus>> ALLOWED_TRANSITIONS = Map.of(
            ApplicationStatus.APPLIED, java.util.Set.of(ApplicationStatus.SCREENING, ApplicationStatus.SHORTLISTED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN),
            ApplicationStatus.SCREENING, java.util.Set.of(ApplicationStatus.SHORTLISTED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN),
            ApplicationStatus.SHORTLISTED, java.util.Set.of(ApplicationStatus.INTERVIEW_SCHEDULED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN),
            ApplicationStatus.INTERVIEW_SCHEDULED, java.util.Set.of(ApplicationStatus.INTERVIEW_COMPLETED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN),
            ApplicationStatus.INTERVIEW_COMPLETED, java.util.Set.of(ApplicationStatus.OFFER_EXTENDED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN),
            ApplicationStatus.OFFER_EXTENDED, java.util.Set.of(ApplicationStatus.OFFER_ACCEPTED, ApplicationStatus.OFFER_DECLINED, ApplicationStatus.WITHDRAWN),
            ApplicationStatus.OFFER_ACCEPTED, java.util.Set.of(),
            ApplicationStatus.OFFER_DECLINED, java.util.Set.of(),
            ApplicationStatus.REJECTED, java.util.Set.of(),
            ApplicationStatus.WITHDRAWN, java.util.Set.of()
    );

    @Value("${kafka.topics.application-created:application.created}")
    private String applicationCreatedTopic;

    @Value("${kafka.topics.application-shortlisted:application.shortlisted}")
    private String applicationShortlistedTopic;

    @Value("${kafka.topics.application-rejected:application.rejected}")
    private String applicationRejectedTopic;

    @Value("${kafka.topics.application-hired:application.hired}")
    private String applicationHiredTopic;

    @Transactional
    public ApplicationResponse applyForJob(ApplyRequest req, UUID candidateId) {
        return applyForJob(req, candidateId, null);
    }

    @Transactional
    public ApplicationResponse applyForJob(ApplyRequest req, UUID candidateId, String candidateEmail) {
        if (applicationRepository.existsByJobIdAndCandidateId(req.jobId(), candidateId)) {
            throw new IllegalArgumentException("You have already applied for this position");
        }

        Application application = Application.builder()
                .jobId(req.jobId())
                .candidateId(candidateId)
                .companyId(req.companyId())
                .candidateEmail(candidateEmail)
                .status(ApplicationStatus.APPLIED)
                .build();

        application = applicationRepository.save(application);
        recordHistory(application.getId(), null, ApplicationStatus.APPLIED, "CANDIDATE", "Application submitted");

        java.util.Map<String, Object> createdPayload = new java.util.HashMap<>();
        createdPayload.put("applicationId", application.getId().toString());
        createdPayload.put("jobId", application.getJobId().toString());
        createdPayload.put("candidateId", application.getCandidateId().toString());
        createdPayload.put("companyId", application.getCompanyId().toString());
        createdPayload.put("status", application.getStatus().name());
        if (candidateEmail != null && !candidateEmail.isBlank()) {
            createdPayload.put("candidateEmail", candidateEmail);
        }

        // Persist in outbox and emit Kafka event so AI fit evaluation runs reliably without dual-write data loss.
        publishEvent(applicationCreatedTopic, application.getId(), createdPayload);

        log.info("Candidate {} applied for job {}: applicationId={}", candidateId, req.jobId(), application.getId());
        return mapToResponse(application);
    }

    private static final java.util.Set<ApplicationStatus> CANDIDATE_ACTIONS = java.util.Set.of(
            ApplicationStatus.WITHDRAWN,
            ApplicationStatus.OFFER_ACCEPTED,
            ApplicationStatus.OFFER_DECLINED
    );

    @Transactional
    public ApplicationResponse transitionStatus(UUID applicationId, ApplicationStatus targetStatus, String reason, String actor) {
        return transitionStatus(applicationId, targetStatus, reason, actor, null);
    }

    @Transactional
    public ApplicationResponse transitionStatus(UUID applicationId, ApplicationStatus targetStatus, String reason, String actorRole, UUID actorUserId) {
        Application application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Application not found: " + applicationId));

        if (actorUserId != null) {
            enforceTransitionAuthorization(application, targetStatus, actorRole, actorUserId);
        }

        ApplicationStatus currentStatus = application.getStatus();

        // Enforce state transition rules
        java.util.Set<ApplicationStatus> allowed = ALLOWED_TRANSITIONS.getOrDefault(currentStatus, java.util.Set.of());
        if (!allowed.contains(targetStatus)) {
            throw new IllegalArgumentException(
                    String.format("Invalid status transition from '%s' to '%s'", currentStatus, targetStatus)
            );
        }

        application.setStatus(targetStatus);
        if (targetStatus == ApplicationStatus.REJECTED) {
            application.setRejectionReason(reason);
        }

        application = applicationRepository.save(application);
        recordHistory(applicationId, currentStatus, targetStatus, actorRole, reason);

        // Notify downstream systems (Kafka) including candidateEmail when present so email alerts trigger reliably.
        if (targetStatus == ApplicationStatus.SHORTLISTED) {
            java.util.Map<String, Object> payload = new java.util.HashMap<>();
            payload.put("applicationId", applicationId.toString());
            payload.put("jobId", application.getJobId().toString());
            payload.put("candidateId", application.getCandidateId().toString());
            if (application.getCandidateEmail() != null && !application.getCandidateEmail().isBlank()) {
                payload.put("candidateEmail", application.getCandidateEmail());
            }
            publishEvent(applicationShortlistedTopic, applicationId, payload);
        } else if (targetStatus == ApplicationStatus.REJECTED) {
            java.util.Map<String, Object> payload = new java.util.HashMap<>();
            payload.put("applicationId", applicationId.toString());
            payload.put("candidateId", application.getCandidateId() != null ? application.getCandidateId().toString() : "");
            payload.put("reason", reason != null ? reason : "Not selected");
            if (application.getCandidateEmail() != null && !application.getCandidateEmail().isBlank()) {
                payload.put("candidateEmail", application.getCandidateEmail());
            }
            publishEvent(applicationRejectedTopic, applicationId, payload);
        } else if (targetStatus == ApplicationStatus.OFFER_ACCEPTED) {
            java.util.Map<String, Object> payload = new java.util.HashMap<>();
            payload.put("applicationId", applicationId.toString());
            payload.put("jobId", application.getJobId().toString());
            payload.put("candidateId", application.getCandidateId().toString());
            if (application.getCandidateEmail() != null && !application.getCandidateEmail().isBlank()) {
                payload.put("candidateEmail", application.getCandidateEmail());
            }
            publishEvent(applicationHiredTopic, applicationId, payload);
        }

        return mapToResponse(application);
    }

    /**
     * Idempotent Kafka consumer: Listens for AI Service `ai.match.completed`
     * Uses Inbox pattern to prevent duplicate saga transitions.
     */
    @KafkaListener(topics = "${kafka.topics.ai-match-completed:ai.match.completed}", groupId = "pipeline-service-group")
    @Transactional
    public void handleAiMatchCompleted(String message) {
        try {
            JsonNode root = objectMapper.readTree(message);
            if (!root.has("applicationId") || root.get("applicationId").asText("").isBlank()) {
                return;
            }
            // Derive a deterministic fallback key when messageId is absent so Kafka redeliveries still deduplicate cleanly.
            String messageId = (root.has("messageId") && !root.get("messageId").asText("").isBlank())
                    ? root.get("messageId").asText()
                    : "ai-match:" + root.get("applicationId").asText() + ":" + message.hashCode();

            // Idempotency check via InboxEvent table + unique-constraint fallback against concurrent consumer races.
            if (inboxRepository.existsByMessageId(messageId)) {
                log.info("Duplicate ai.match.completed message skipped: messageId={}", messageId);
                return;
            }

            try {
                inboxRepository.save(InboxEvent.builder()
                        .messageId(messageId)
                        .topic("ai.match.completed")
                        .payload(message)
                        .build());
            } catch (DataIntegrityViolationException duplicateEx) {
                log.info("Concurrent duplicate ai.match.completed skipped by DB unique constraint: messageId={}", messageId);
                return;
            }

            UUID applicationId = UUID.fromString(root.get("applicationId").asText());
            int score = root.path("score").asInt(0);
            String reason = root.has("reason") ? root.get("reason").asText() : "";

            Application app = applicationRepository.findById(applicationId).orElse(null);
            if (app == null) {
                log.warn("Application not found for ai.match.completed: {}", applicationId);
                return;
            }

            app.setAiMatchScore(score);
            app.setAiMatchReason(reason);

            // Saga automated decision rule:
            // Score >= 75 auto-advances to SHORTLISTED; otherwise moves to SCREENING
            if (score >= 75 && app.getStatus() == ApplicationStatus.APPLIED) {
                transitionStatus(applicationId, ApplicationStatus.SHORTLISTED, "Auto-shortlisted by AI score: " + score, "AI_SYSTEM");
            } else if (app.getStatus() == ApplicationStatus.APPLIED) {
                transitionStatus(applicationId, ApplicationStatus.SCREENING, "Moved to recruiter review. AI score: " + score, "AI_SYSTEM");
            } else {
                applicationRepository.save(app);
            }

            log.info("Processed AI match for applicationId={}, score={}", applicationId, score);

        } catch (Exception e) {
            log.error("Failed to handle ai.match.completed: {}", e.getMessage(), e);
        }
    }

    private void recordHistory(UUID appId, ApplicationStatus from, ApplicationStatus to, String actor, String reason) {
        eventRepository.save(ApplicationEvent.builder()
                .applicationId(appId)
                .fromStatus(from)
                .toStatus(to)
                .triggeredBy(actor)
                .reason(reason)
                .build());
    }

    private void publishEvent(String topic, UUID key, Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            if (outboxEventRepository != null) {
                // Persist in the caller's transaction so PipelineOutboxPublisher relays only committed events (zero ghost/cross-thread session issues).
                outboxEventRepository.save(OutboxEvent.builder()
                        .aggregateId(key)
                        .aggregateType("Application")
                        .eventType(topic)
                        .topic(topic)
                        .payload(json)
                        .published(false)
                        .build());
                return;
            }
            kafkaTemplate.send(topic, key.toString(), json);
        } catch (Exception e) {
            log.error("Failed to publish Kafka event to {}: {}", topic, e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public java.util.List<ApplicationEvent> getApplicationHistory(UUID applicationId, UUID actorUserId, String role) {
        Application application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("Application not found: " + applicationId));
        boolean isAdmin = "ADMIN".equalsIgnoreCase(role);
        boolean isOwner = actorUserId.equals(application.getCandidateId()) || actorUserId.equals(application.getCompanyId());
        if (!isAdmin && !isOwner) {
            throw new SecurityException("Unauthorized to view events for application " + applicationId);
        }
        return eventRepository.findByApplicationIdOrderByCreatedAtAsc(applicationId);
    }

    private void enforceTransitionAuthorization(Application application, ApplicationStatus targetStatus, String actorRole, UUID actorUserId) {
        if (actorRole == null || actorRole.isBlank()) {
            throw new SecurityException("Missing user role");
        }
        String normalizedRole = actorRole.trim().toUpperCase();
        if ("ADMIN".equals(normalizedRole)) {
            return;
        }
        if ("CANDIDATE".equals(normalizedRole)) {
            if (!actorUserId.equals(application.getCandidateId())) {
                throw new SecurityException("Unauthorized: candidate does not own this application");
            }
            if (!CANDIDATE_ACTIONS.contains(targetStatus)) {
                throw new SecurityException("Unauthorized: candidates cannot move applications to " + targetStatus);
            }
            return;
        }
        if ("RECRUITER".equals(normalizedRole) || "COMPANY".equals(normalizedRole)) {
            if (CANDIDATE_ACTIONS.contains(targetStatus)) {
                throw new SecurityException("Unauthorized: only candidates can perform " + targetStatus);
            }
            if (application.getCompanyId() != null && !actorUserId.equals(application.getCompanyId())) {
                throw new SecurityException("Unauthorized: recruiter/company does not own this application");
            }
            return;
        }
        throw new SecurityException("Unauthorized role: " + actorRole);
    }

    public ApplicationResponse mapToResponse(Application a) {
        return new ApplicationResponse(
                a.getId(), a.getJobId(), a.getCandidateId(), a.getCompanyId(),
                a.getStatus(), a.getAiMatchScore(), a.getAiMatchReason(),
                a.getRejectionReason(), a.getCreatedAt(), a.getUpdatedAt()
        );
    }
}
