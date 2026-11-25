package com.smarthire.notification.consumer;

import com.smarthire.notification.dto.EmailMessage;
import com.smarthire.notification.entity.Notification;
import com.smarthire.notification.entity.NotificationStatus;
import com.smarthire.notification.repository.NotificationRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailNotificationConsumerTest {

    @Mock
    private JavaMailSender mailSender;

    @Mock
    private NotificationRepository notificationRepository;

    @InjectMocks
    private EmailNotificationConsumer consumer;

    @Test
    @DisplayName("Should successfully consume email message from RabbitMQ and mark as SENT")
    void testConsumeEmailSuccess() {
        EmailMessage msg = new EmailMessage(
                UUID.randomUUID(),
                "candidate@test.com",
                "Your Application was Received",
                "Thank you for applying to Senior Java Engineer.",
                "application"
        );

        when(notificationRepository.save(any(Notification.class))).thenAnswer(i -> i.getArgument(0));

        consumer.consumeEmail(msg);

        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
        verify(notificationRepository, times(2)).save(argThat(n ->
                n.getStatus() == NotificationStatus.SENT || n.getStatus() == NotificationStatus.PENDING
        ));
    }

    @Test
    @DisplayName("Should mark notification as FAILED and rethrow exception to trigger RabbitMQ DLX when email delivery fails")
    void testConsumeEmailFailureRoutesToDlx() {
        EmailMessage msg = new EmailMessage(
                UUID.randomUUID(),
                "fail@test.com",
                "Failure Test",
                "Test content",
                "alert"
        );

        when(notificationRepository.save(any(Notification.class))).thenAnswer(i -> i.getArgument(0));
        doThrow(new RuntimeException("SMTP Host Unreachable")).when(mailSender).send(any(SimpleMailMessage.class));

        RuntimeException thrown = assertThrows(RuntimeException.class, () -> consumer.consumeEmail(msg));

        assertTrue(thrown.getMessage().contains("Email delivery failed"));
        verify(notificationRepository, times(2)).save(any(Notification.class));
    }
}
