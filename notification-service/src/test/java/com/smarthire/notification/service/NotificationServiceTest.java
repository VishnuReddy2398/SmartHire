package com.smarthire.notification.service;

import com.smarthire.notification.dto.EmailMessage;
import com.smarthire.notification.entity.Notification;
import com.smarthire.notification.entity.NotificationStatus;
import com.smarthire.notification.entity.NotificationType;
import com.smarthire.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private NotificationRepository notificationRepository;

    @InjectMocks
    private NotificationService notificationService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(notificationService, "directExchange", "notification.direct");
        ReflectionTestUtils.setField(notificationService, "emailRoutingKey", "email.send");
    }

    @Test
    @DisplayName("Should queue email notification to RabbitMQ exchange")
    void testQueueEmailNotification() {
        UUID recipientId = UUID.randomUUID();
        notificationService.queueEmailNotification(recipientId, "user@example.com", "Interview Invitation", "Hello Candidate");

        verify(rabbitTemplate, times(1)).convertAndSend(
                eq("notification.direct"),
                eq("email.send"),
                any(EmailMessage.class)
        );
    }

    @Test
    @DisplayName("Should retrieve paginated user notifications")
    void testGetMyNotifications() {
        UUID userId = UUID.randomUUID();
        Notification n = Notification.builder()
                .recipientId(userId)
                .type(NotificationType.IN_APP)
                .title("Status Updated")
                .status(NotificationStatus.PENDING)
                .build();

        Page<Notification> page = new PageImpl<>(List.of(n));
        when(notificationRepository.findByRecipientIdOrderByCreatedAtDesc(eq(userId), any())).thenReturn(page);

        Page<Notification> result = notificationService.getMyNotifications(userId, PageRequest.of(0, 10));

        assertNotNull(result);
        assertEquals(1, result.getTotalElements());
        assertEquals("Status Updated", result.getContent().get(0).getTitle());
    }

    @Test
    @DisplayName("Should mark notification as READ when user owns it")
    void testMarkAsReadSuccess() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        Notification n = Notification.builder()
                .id(notificationId)
                .recipientId(userId)
                .status(NotificationStatus.PENDING)
                .build();

        when(notificationRepository.findById(notificationId)).thenReturn(Optional.of(n));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(i -> i.getArgument(0));

        notificationService.markAsRead(notificationId, userId);

        assertEquals(NotificationStatus.READ, n.getStatus());
        assertNotNull(n.getReadAt());
        verify(notificationRepository, times(1)).save(n);
    }

    @Test
    @DisplayName("Should throw SecurityException when unauthorized user attempts to mark notification as read")
    void testMarkAsReadUnauthorized() {
        UUID ownerId = UUID.randomUUID();
        UUID unauthorizedUser = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        Notification n = Notification.builder()
                .id(notificationId)
                .recipientId(ownerId)
                .build();

        when(notificationRepository.findById(notificationId)).thenReturn(Optional.of(n));

        assertThrows(SecurityException.class, () -> notificationService.markAsRead(notificationId, unauthorizedUser));
        verify(notificationRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should throw IllegalArgumentException when notification not found")
    void testMarkAsReadNotFound() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();

        when(notificationRepository.findById(notificationId)).thenReturn(Optional.empty());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> notificationService.markAsRead(notificationId, userId));

        assertTrue(ex.getMessage().contains("Notification not found"));
        verify(notificationRepository, never()).save(any());
    }

    @Test
    @DisplayName("Hardening: Reject CRLF email header injection in recipient email or subject")
    void testRejectEmailHeaderInjection() {
        UUID recipientId = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class, () ->
                notificationService.queueEmailNotification(recipientId, "user@test.com\r\nBcc: attacker@evil.com", "Hi", "Body"));
        assertThrows(IllegalArgumentException.class, () ->
                notificationService.queueEmailNotification(recipientId, "user@test.com", "Subject\nX-Injected: yes", "Body"));
        assertThrows(IllegalArgumentException.class, () ->
                notificationService.queueEmailNotification(recipientId, "not-an-email", "Hi", "Body"));

        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }
}
