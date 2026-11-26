package com.smarthire.search.exception;

import com.smarthire.search.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SearchSecurityAndExceptionTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("GlobalExceptionHandler should return structured 400, 403, and 500 responses")
    void testExceptionHandlers() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/search/candidates");

        var badReq = handler.handleIllegalArgument(new IllegalArgumentException("Bad query"), req);
        assertEquals(400, badReq.getStatusCode().value());

        var forbidden = handler.handleSecurity(new SecurityException("Recruiter only"), req);
        assertEquals(403, forbidden.getStatusCode().value());

        var err = handler.handleGeneral(new RuntimeException("ES timeout"), req);
        assertEquals(500, err.getStatusCode().value());
    }

    @Test
    @DisplayName("SecurityConfig should convert JWT role claim to ROLE_ authority")
    void testJwtRoleConverter() {
        SecurityConfig config = new SecurityConfig();
        assertNotNull(config.jwtDecoder("404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970"));
        Jwt jwt = new Jwt("tok", Instant.now(), Instant.now().plusSeconds(60),
                Map.of("alg", "HS256"), Map.of("sub", "u1", "role", "RECRUITER"));
        var auth = config.jwtAuthenticationConverter().convert(jwt);
        assertNotNull(auth);
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_RECRUITER")));
    }
}
