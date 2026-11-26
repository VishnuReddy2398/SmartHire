package com.smarthire.pipeline.exception;

import com.smarthire.pipeline.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PipelineSecurityAndExceptionTest {

    @Test
    @DisplayName("GlobalExceptionHandler should map 400, 403, and 500 cleanly")
    void testExceptionHandlers() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest req = new MockHttpServletRequest("PUT", "/api/applications/1/status");

        assertEquals(400, handler.handleNotFound(new IllegalArgumentException("Invalid transition"), req).getStatusCode().value());
        assertEquals(403, handler.handleSecurity(new SecurityException("Forbidden"), req).getStatusCode().value());
        assertEquals(409, handler.handleConflict(new org.springframework.dao.OptimisticLockingFailureException("stale"), req).getStatusCode().value());
        assertEquals(500, handler.handleGeneral(new RuntimeException("Saga error"), req).getStatusCode().value());
    }

    @Test
    @DisplayName("SecurityConfig should build JwtDecoder and extract ROLE_ authority")
    void testSecurityConfig() {
        SecurityConfig config = new SecurityConfig();
        assertNotNull(config.jwtDecoder("404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970"));
        Jwt jwt = new Jwt("tok", Instant.now(), Instant.now().plusSeconds(60),
                Map.of("alg", "HS256"), Map.of("sub", "u1", "role", "CANDIDATE"));
        var auth = config.jwtAuthenticationConverter().convert(jwt);
        assertNotNull(auth);
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_CANDIDATE")));
    }
}
