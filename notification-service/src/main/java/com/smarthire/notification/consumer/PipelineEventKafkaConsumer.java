package com.smarthire.notification.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.notification.entity.Notification;
import com.smarthire.notification.entity.NotificationStatus;
import com.smarthire.notification.entity.NotificationType;
import com.smarthire.notification.repository.NotificationRepository;
import com.smarthire.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class PipelineEventKafkaConsumer {

    private final NotificationRepository notificationRepository;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "${kafka.topics.application-created:application.created}", groupId = "notification-service-group")
    public void onApplicationCreated(String message) {
        processPipelineEvent(message, "Application Submitted",
                "Your application has been submitted and queued for AI fit evaluation.");
    }

    @KafkaListener(topics = "${kafka.topics.application-shortlisted:application.shortlisted}", groupId = "notification-service-group")
    public void onApplicationShortlisted(String message) {
        processPipelineEvent(message, "Application Shortlisted",
                "Congratulations! Your application has been shortlisted for recruiter review.");
    }

    @KafkaListener(topics = "${kafka.topics.application-rejected:application.rejected}", groupId = "notification-service-group")
    public void onApplicationRejected(String message) {
        processPipelineEvent(message, "Application Status Update",
                "Thank you for applying. Unfortunately, your application was not selected at this stage.");
    }

    @KafkaListener(topics = "${kafka.topics.application-hired:application.hired}", groupId = "notification-service-group")
    public void onApplicationHired(String message) {
        processPipelineEvent(message, "Offer Accepted / Hired",
                "Welcome aboard! Your offer acceptance has been confirmed in SmartHire.");
    }

    private void processPipelineEvent(String message, String title, String content) {
        try {
            JsonNode root = objectMapper.readTree(message);
            if (!root.has("candidateId")) {
                return;
            }
            UUID recipientId = UUID.fromString(root.get("candidateId").asText());

            Notification inApp = Notification.builder()
                    .recipientId(recipientId)
                    .type(NotificationType.IN_APP)
                    .title(title)
                    .content(content)
                    .status(NotificationStatus.SENT)
                    .build();
            notificationRepository.save(inApp);

            if (root.has("candidateEmail") && !root.get("candidateEmail").asText("").isBlank()) {
                notificationService.queueEmailNotification(
                        recipientId,
                        root.get("candidateEmail").asText(),
                        title,
                        content
                );
            }
            log.info("Recorded pipeline notification '{}' for recipientId={}", title, recipientId);
        } catch (Exception e) {
            log.error("Failed to process pipeline Kafka event for notifications: {}", e.getMessage());
        }
    }
}
