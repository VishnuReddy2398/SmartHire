package com.smarthire.candidate.exception;

import com.smarthire.candidate.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CandidateSecurityAndExceptionTest {

    @Test
    @DisplayName("GlobalExceptionHandler should map 404, 400, 403, 409, 413, and 500 cleanly")
    void testExceptionHandlers() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/candidates/1");

        assertEquals(404, handler.handleNotFound(new com.smarthire.candidate.exception.ResourceNotFoundException("Not found"), req).getStatusCode().value());
        assertEquals(400, handler.handleIllegalArgument(new IllegalArgumentException("Bad input"), req).getStatusCode().value());
        assertEquals(403, handler.handleSecurity(new SecurityException("Private"), req).getStatusCode().value());
        assertEquals(409, handler.handleConflict(new org.springframework.dao.OptimisticLockingFailureException("Conflict"), req).getStatusCode().value());
        assertEquals(413, handler.handlePayloadTooLarge(new org.springframework.web.multipart.MaxUploadSizeExceededException(1024L), req).getStatusCode().value());
        assertEquals(500, handler.handleGeneral(new RuntimeException("IO fail"), req).getStatusCode().value());
    }

    @Test
    @DisplayName("SecurityConfig should build JwtDecoder and map role claim")
    void testSecurityConfig() {
        SecurityConfig config = new SecurityConfig();
        assertThrows(IllegalArgumentException.class, () -> config.jwtDecoder("weak"));
        assertNotNull(config.jwtDecoder("404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970"));
        Jwt jwt = new Jwt("tok", Instant.now(), Instant.now().plusSeconds(60),
                Map.of("alg", "HS256"), Map.of("sub", "u1", "role", "CANDIDATE"));
        var auth = config.jwtAuthenticationConverter().convert(jwt);
        assertNotNull(auth);
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_CANDIDATE")));
    }
}
