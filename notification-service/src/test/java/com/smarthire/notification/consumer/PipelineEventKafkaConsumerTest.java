package com.smarthire.notification.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.notification.entity.Notification;
import com.smarthire.notification.entity.NotificationStatus;
import com.smarthire.notification.entity.NotificationType;
import com.smarthire.notification.repository.NotificationRepository;
import com.smarthire.notification.service.NotificationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PipelineEventKafkaConsumerTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private NotificationService notificationService;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private PipelineEventKafkaConsumer consumer;

    @Test
    @DisplayName("Should save in-app notification and queue email when application.shortlisted arrives")
    void testOnApplicationShortlistedWithEmail() {
        UUID candId = UUID.randomUUID();
        String msg = """
                {
                    "applicationId": "%s",
                    "candidateId": "%s",
                    "candidateEmail": "alex@example.com"
                }
                """.formatted(UUID.randomUUID(), candId);

        consumer.onApplicationShortlisted(msg);

        verify(notificationRepository, times(1)).save(argThat(n ->
                n.getRecipientId().equals(candId)
                        && n.getType() == NotificationType.IN_APP
                        && n.getStatus() == NotificationStatus.SENT
                        && n.getTitle().equals("Application Shortlisted")
        ));
        verify(notificationService, times(1)).queueEmailNotification(
                eq(candId), eq("alex@example.com"), eq("Application Shortlisted"), anyString());
    }

    @Test
    @DisplayName("Should record in-app alerts for created, rejected, and hired Kafka events")
    void testOtherPipelineEvents() {
        UUID candId = UUID.randomUUID();
        String msg = """
                { "applicationId": "%s", "candidateId": "%s" }
                """.formatted(UUID.randomUUID(), candId);

        consumer.onApplicationCreated(msg);
        consumer.onApplicationRejected(msg);
        consumer.onApplicationHired(msg);

        verify(notificationRepository, times(3)).save(any(Notification.class));
        verify(notificationService, never()).queueEmailNotification(any(), any(), any(), any());
    }

    @Test
    @DisplayName("Should ignore malformed JSON gracefully")
    void testMalformedJsonIgnored() {
        consumer.onApplicationCreated("{ invalid");
        verify(notificationRepository, never()).save(any());
    }
}
