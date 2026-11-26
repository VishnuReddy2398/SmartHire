package com.smarthire.auth.security;

import com.smarthire.auth.entity.Role;
import com.smarthire.auth.entity.User;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JwtTokenProviderTest {

    private JwtTokenProvider jwtTokenProvider;
    private final String secret = "dGhpcy1pcy1hLXZlcnktc2VjdXJlLTI1Ni1iaXQtbG9uZy1zZWNyZXQta2V5LWZvci10ZXN0aW5n"; // 256+ bit secret

    @BeforeEach
    void setUp() {
        jwtTokenProvider = new JwtTokenProvider(secret, 900000L, "http://smarthire.internal");
    }

    @Test
    @DisplayName("Should generate valid JWT access token and extract correct claims")
    void testGenerateAndValidateToken() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        User user = User.builder()
                .id(userId)
                .email("recruiter@tech.eu")
                .firstName("John")
                .lastName("Recruiter")
                .role(Role.RECRUITER)
                .companyId(companyId)
                .build();

        String token = jwtTokenProvider.generateAccessToken(user);

        assertNotNull(token);
        assertTrue(jwtTokenProvider.validateToken(token));
        assertEquals(userId, jwtTokenProvider.getUserId(token));
        assertEquals("recruiter@tech.eu", jwtTokenProvider.getEmail(token));
        assertEquals("RECRUITER", jwtTokenProvider.getRole(token));

        Claims claims = jwtTokenProvider.getClaims(token);
        assertEquals("John", claims.get("firstName"));
        assertEquals("Recruiter", claims.get("lastName"));
        assertEquals(companyId.toString(), claims.get("companyId"));
    }

    @Test
    @DisplayName("Should return false for invalid or tampered JWT token")
    void testValidateInvalidToken() {
        assertFalse(jwtTokenProvider.validateToken("invalid.token.structure"));
        assertFalse(jwtTokenProvider.validateToken(""));
        assertFalse(jwtTokenProvider.validateToken(null));
    }

    @Test
    @DisplayName("Hardening: Reject weak JWT secret shorter than 256 bits")
    void testRejectWeakSecret() {
        assertThrows(IllegalArgumentException.class, () -> new JwtTokenProvider("short_secret", 900000L, "issuer"));
        assertThrows(IllegalArgumentException.class, () -> new JwtTokenProvider(null, 900000L, "issuer"));
    }
}
