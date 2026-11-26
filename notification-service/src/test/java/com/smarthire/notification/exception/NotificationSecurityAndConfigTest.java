package com.smarthire.notification.exception;

import com.smarthire.notification.config.RabbitMQConfig;
import com.smarthire.notification.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class NotificationSecurityAndConfigTest {

    @Test
    @DisplayName("GlobalExceptionHandler should map 400, 403, 404, and 500 cleanly")
    void testExceptionHandlers() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/notifications/send-email");
        assertEquals(404, handler.handleNotFound(new ResourceNotFoundException("Not found"), req).getStatusCode().value());
        assertEquals(400, handler.handleIllegalArgument(new IllegalArgumentException("Bad args"), req).getStatusCode().value());
        assertEquals(403, handler.handleSecurity(new SecurityException("Forbidden"), req).getStatusCode().value());
        assertEquals(500, handler.handleGeneral(new RuntimeException("SMTP down"), req).getStatusCode().value());
    }

    @Test
    @DisplayName("SecurityConfig & RabbitMQConfig should initialize exchanges, DLX, queues, and JwtDecoder")
    void testConfigs() {
        SecurityConfig securityConfig = new SecurityConfig();
        assertThrows(IllegalArgumentException.class, () -> securityConfig.jwtDecoder("weak"));
        assertNotNull(securityConfig.jwtDecoder("404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970"));
        Jwt jwt = new Jwt("tok", Instant.now(), Instant.now().plusSeconds(60),
                Map.of("alg", "HS256"), Map.of("sub", "u1", "role", "RECRUITER"));
        assertTrue(securityConfig.jwtAuthenticationConverter().convert(jwt)
                .getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_RECRUITER")));

        RabbitMQConfig rabbitConfig = new RabbitMQConfig();
        ReflectionTestUtils.setField(rabbitConfig, "directExchangeName", "notification.direct");
        ReflectionTestUtils.setField(rabbitConfig, "dlxExchangeName", "notification.dlx");
        ReflectionTestUtils.setField(rabbitConfig, "emailQueueName", "email.queue");
        ReflectionTestUtils.setField(rabbitConfig, "inappQueueName", "inapp.queue");
        ReflectionTestUtils.setField(rabbitConfig, "dlqName", "notification.dlq");
        ReflectionTestUtils.setField(rabbitConfig, "emailRoutingKey", "email.send");
        ReflectionTestUtils.setField(rabbitConfig, "inappRoutingKey", "inapp.send");

        assertEquals("notification.direct", rabbitConfig.directExchange().getName());
        assertEquals("notification.dlx", rabbitConfig.deadLetterExchange().getName());
        assertEquals("notification.dlq", rabbitConfig.deadLetterQueue().getName());
        assertEquals("email.queue", rabbitConfig.emailQueue().getName());
        assertEquals("inapp.queue", rabbitConfig.inappQueue().getName());
        assertNotNull(rabbitConfig.dlqBinding());
        assertNotNull(rabbitConfig.emailBinding());
        assertNotNull(rabbitConfig.inappBinding());
        assertNotNull(rabbitConfig.rabbitTemplate(mock(ConnectionFactory.class)));
    }
}
