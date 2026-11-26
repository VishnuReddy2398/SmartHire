package com.smarthire.notification.service;

import com.smarthire.notification.dto.EmailMessage;
import com.smarthire.notification.entity.Notification;
import com.smarthire.notification.entity.NotificationStatus;
import com.smarthire.notification.exception.ResourceNotFoundException;
import com.smarthire.notification.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final RabbitTemplate rabbitTemplate;
    private final NotificationRepository notificationRepository;

    @Value("${rabbitmq.exchanges.direct:notification.direct}")
    private String directExchange;

    @Value("${rabbitmq.routing-keys.email:email.send}")
    private String emailRoutingKey;

    public void queueEmailNotification(UUID recipientId, String email, String subject, String content) {
        if (recipientId == null) {
            throw new IllegalArgumentException("Recipient ID is required");
        }
        // Reject CR/LF control characters to prevent SMTP header injection against the mail relay.
        if (email == null || email.contains("\r") || email.contains("\n") || !email.contains("@")) {
            throw new IllegalArgumentException("Invalid recipient email address");
        }
        if (subject == null || subject.contains("\r") || subject.contains("\n") || subject.length() > 250) {
            throw new IllegalArgumentException("Invalid email subject");
        }
        if (content != null && content.length() > 20000) {
            throw new IllegalArgumentException("Email body exceeds 20000 character limit");
        }
        EmailMessage message = new EmailMessage(recipientId, email.trim(), subject.trim(), content, "general");
        rabbitTemplate.convertAndSend(directExchange, emailRoutingKey, message);
        log.info("Dispatched email message to RabbitMQ exchange {} with routingKey {}", directExchange, emailRoutingKey);
    }

    @Transactional(readOnly = true)
    public Page<Notification> getMyNotifications(UUID userId, Pageable pageable) {
        return notificationRepository.findByRecipientIdOrderByCreatedAtDesc(userId, pageable);
    }

    @Transactional
    public void markAsRead(UUID notificationId, UUID userId) {
        Notification n = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        if (!n.getRecipientId().equals(userId)) {
            throw new SecurityException("Unauthorized");
        }
        n.setStatus(NotificationStatus.READ);
        n.setReadAt(Instant.now());
        notificationRepository.save(n);
    }
}
