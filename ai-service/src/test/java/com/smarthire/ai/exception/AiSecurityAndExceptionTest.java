package com.smarthire.ai.exception;

import com.smarthire.ai.config.AiConfig;
import com.smarthire.ai.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class AiSecurityAndExceptionTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("GlobalExceptionHandler should map IllegalArgument, SecurityException, and RuntimeException")
    void testExceptionHandlers() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/ai/chat");

        assertEquals(400, handler.handleIllegalArgument(new IllegalArgumentException("Bad input"), req).getStatusCode().value());
        assertEquals(403, handler.handleSecurity(new SecurityException("Denied"), req).getStatusCode().value());
        assertEquals(413, handler.handlePayloadTooLarge(new org.springframework.web.multipart.MaxUploadSizeExceededException(1024L), req).getStatusCode().value());
        assertEquals(500, handler.handleGeneral(new RuntimeException("LLM error"), req).getStatusCode().value());
    }

    @Test
    @DisplayName("SecurityConfig & AiConfig should instantiate HS256 JwtDecoder and ChatClient")
    void testConfigBeans() {
        SecurityConfig securityConfig = new SecurityConfig();
        assertThrows(IllegalArgumentException.class, () -> securityConfig.jwtDecoder("too-short"));
        assertNotNull(securityConfig.jwtDecoder("404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970"));
        Jwt jwt = new Jwt("tok", Instant.now(), Instant.now().plusSeconds(60),
                Map.of("alg", "HS256"), Map.of("sub", "u1", "role", "RECRUITER"));
        var token = securityConfig.jwtAuthenticationConverter().convert(jwt);
        assertNotNull(token);
        assertTrue(token.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_RECRUITER")));

        AiConfig aiConfig = new AiConfig();
        assertNotNull(aiConfig.chatClient(mock(ChatModel.class)));
    }
}
