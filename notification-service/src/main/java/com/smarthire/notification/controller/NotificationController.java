package com.smarthire.notification.controller;

import com.smarthire.notification.entity.Notification;
import com.smarthire.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    public ResponseEntity<Page<Notification>> getMyNotifications(
            @RequestHeader("X-User-Id") String userId,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(notificationService.getMyNotifications(UUID.fromString(userId), pageable));
    }

    @PutMapping("/{id}/read")
    public ResponseEntity<Void> markAsRead(
            @PathVariable UUID id,
            @RequestHeader("X-User-Id") String userId) {
        notificationService.markAsRead(id, UUID.fromString(userId));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/send-email")
    public ResponseEntity<Map<String, String>> sendEmailManual(
            @RequestParam UUID recipientId,
            @RequestParam String email,
            @RequestParam String subject,
            @RequestParam String content) {
        notificationService.queueEmailNotification(recipientId, email, subject, content);
        return ResponseEntity.ok(Map.of("status", "QUEUED_IN_RABBITMQ"));
    }
}
