package com.smarthire.notification.consumer;

import com.smarthire.notification.dto.EmailMessage;
import com.smarthire.notification.entity.Notification;
import com.smarthire.notification.entity.NotificationStatus;
import com.smarthire.notification.entity.NotificationType;
import com.smarthire.notification.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: COMPETING CONSUMER WITH DEAD-LETTER EXCHANGE (DLX / DLQ)
 * ====================================================================================
 * 
 * 1. RESILIENT ASYNCHRONOUS CONSUMER:
 *    - Purpose: Processes outgoing notification emails off the main transactional request paths.
 *    - Listener: Listens on `email.queue` with prefetch = 10 for high message throughput.
 * 
 * 2. DEAD-LETTER ROUTING ON TRANSIENT / PERMANENT FAILURE:
 *    - Mechanism: If SMTP delivery fails (e.g. SMTP server down, invalid recipient MX, quota reached),
 *      the exception causes Spring AMQP to reject the message (default-requeue-rejected = false).
 *    - DLX Forwarding: RabbitMQ broker immediately re-routes the rejected message via `notification.dlx`
 *      to the `notification.dlq` (Dead Letter Queue).
 *    - Benefit: Prevents poison messages from blocking the email queue while allowing operations
 *      teams to inspect and replay failed notifications.
 * ====================================================================================
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmailNotificationConsumer {

    private final JavaMailSender mailSender;
    private final NotificationRepository notificationRepository;

    @RabbitListener(queues = "${rabbitmq.queues.email:email.queue}")
    public void consumeEmail(EmailMessage message) {
        log.info("Received email task from RabbitMQ: recipient={}", message.recipientEmail());

        Notification notification = Notification.builder()
                .recipientId(message.recipientId())
                .recipientEmail(message.recipientEmail())
                .type(NotificationType.EMAIL)
                .title(message.subject())
                .content(message.content())
                .status(NotificationStatus.PENDING)
                .build();

        notification = notificationRepository.save(notification);

        try {
            SimpleMailMessage mail = new SimpleMailMessage();
            mail.setTo(message.recipientEmail());
            mail.setSubject(message.subject());
            mail.setText(message.content());
            mail.setFrom("noreply@smarthire.ai");

            mailSender.send(mail);

            notification.setStatus(NotificationStatus.SENT);
            notificationRepository.save(notification);
            log.info("Email delivered successfully to {}", message.recipientEmail());

        } catch (Exception e) {
            log.error("Failed to send email to {}: {}", message.recipientEmail(), e.getMessage());
            notification.setStatus(NotificationStatus.FAILED);
            // Truncate to VARCHAR(300) column bound so long SMTP stack errors still persist audit state cleanly.
            String rawMsg = e.getMessage();
            notification.setErrorMessage(rawMsg != null && rawMsg.length() > 300 ? rawMsg.substring(0, 300) : rawMsg);
            notificationRepository.save(notification);
            // Throw exception so RabbitMQ routes rejected message to DLQ via DLX configuration without requeue loops.
            throw new RuntimeException("Email delivery failed, routing to DLX", e);
        }
    }
}
