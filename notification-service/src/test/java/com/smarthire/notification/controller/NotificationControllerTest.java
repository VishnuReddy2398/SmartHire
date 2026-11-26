package com.smarthire.notification.controller;

import com.smarthire.notification.entity.Notification;
import com.smarthire.notification.entity.NotificationStatus;
import com.smarthire.notification.entity.NotificationType;
import com.smarthire.notification.exception.GlobalExceptionHandler;
import com.smarthire.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class NotificationControllerTest {

    private MockMvc mockMvc;

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private NotificationController notificationController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(notificationController)
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/notifications should return 200 with user's notifications")
    void testGetMyNotifications() throws Exception {
        UUID userId = UUID.randomUUID();
        Notification n = Notification.builder()
                .id(UUID.randomUUID())
                .recipientId(userId)
                .type(NotificationType.IN_APP)
                .title("Interview Invitation")
                .content("Your interview has been scheduled for tomorrow at 2 PM")
                .status(NotificationStatus.PENDING)
                .createdAt(Instant.now())
                .build();

        when(notificationService.getMyNotifications(eq(userId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(n), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/notifications")
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Interview Invitation"))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"));
    }

    @Test
    @DisplayName("PUT /api/notifications/{id}/read should return 204 No Content on success")
    void testMarkAsReadSuccess() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();

        doNothing().when(notificationService).markAsRead(notificationId, userId);

        mockMvc.perform(put("/api/notifications/" + notificationId + "/read")
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isNoContent());

        verify(notificationService, times(1)).markAsRead(notificationId, userId);
    }

    @Test
    @DisplayName("PUT /api/notifications/{id}/read should return 403 when user is unauthorized")
    void testMarkAsReadUnauthorized() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();

        doThrow(new SecurityException("Unauthorized")).when(notificationService).markAsRead(notificationId, userId);

        mockMvc.perform(put("/api/notifications/" + notificationId + "/read")
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"));
    }

    @Test
    @DisplayName("PUT /api/notifications/{id}/read should return 404 when notification does not exist")
    void testMarkAsReadNotFound() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();

        doThrow(new com.smarthire.notification.exception.ResourceNotFoundException("Notification not found"))
                .when(notificationService).markAsRead(notificationId, userId);

        mockMvc.perform(put("/api/notifications/" + notificationId + "/read")
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("POST /api/notifications/send-email should return 200 with QUEUED_IN_RABBITMQ status")
    void testSendEmailManual() throws Exception {
        UUID recipientId = UUID.randomUUID();

        doNothing().when(notificationService).queueEmailNotification(
                eq(recipientId), eq("dev@smarthire.io"), eq("Welcome"), eq("Hello Dev"));

        mockMvc.perform(post("/api/notifications/send-email")
                        .header("X-User-Role", "RECRUITER")
                        .param("recipientId", recipientId.toString())
                        .param("email", "dev@smarthire.io")
                        .param("subject", "Welcome")
                        .param("content", "Hello Dev"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUEUED_IN_RABBITMQ"));

        verify(notificationService, times(1)).queueEmailNotification(
                recipientId, "dev@smarthire.io", "Welcome", "Hello Dev");
    }

    @Test
    @DisplayName("POST /api/notifications/send-email should return 403 Forbidden for CANDIDATE role")
    void testSendEmailForbiddenForCandidate() throws Exception {
        mockMvc.perform(post("/api/notifications/send-email")
                        .header("X-User-Role", "CANDIDATE")
                        .param("recipientId", UUID.randomUUID().toString())
                        .param("email", "victim@smarthire.io")
                        .param("subject", "Spam")
                        .param("content", "Spam body"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(notificationService, never()).queueEmailNotification(any(), any(), any(), any());
    }
}
