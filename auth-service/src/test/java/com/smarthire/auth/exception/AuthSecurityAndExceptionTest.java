package com.smarthire.auth.exception;

import com.smarthire.auth.config.SecurityConfig;
import com.smarthire.auth.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class AuthSecurityAndExceptionTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("GlobalExceptionHandler should map SecurityException and unexpected Exception to structured ErrorResponse")
    void testExceptionHandlers() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/register");

        var forbidden = handler.handleSecurityException(new SecurityException("ADMIN not allowed"), req);
        assertEquals(403, forbidden.getStatusCode().value());
        assertNotNull(forbidden.getBody());
        assertEquals("ADMIN not allowed", forbidden.getBody().message());

        var internal = handler.handleGeneralException(new RuntimeException("DB connection lost"), req);
        assertEquals(500, internal.getStatusCode().value());
        assertEquals(500, internal.getBody().status());
    }

    @Test
    @DisplayName("SecurityConfig should build BCrypt(12) encoder, HS256 JwtDecoder, and UserDetailsService")
    void testSecurityBeans() {
        UserRepository repo = mock(UserRepository.class);
        UUID uid = UUID.randomUUID();
        com.smarthire.auth.entity.User u = com.smarthire.auth.entity.User.builder()
                .id(uid).email("u@test.com").password("encoded").role(com.smarthire.auth.entity.Role.RECRUITER)
                .enabled(true).accountNonLocked(true).build();
        org.mockito.Mockito.when(repo.findByEmail("u@test.com")).thenReturn(java.util.Optional.of(u));
        org.mockito.Mockito.when(repo.findByEmail("missing@test.com")).thenReturn(java.util.Optional.empty());

        SecurityConfig config = new SecurityConfig(repo);
        assertNotNull(config.passwordEncoder());
        assertTrue(config.passwordEncoder().matches("TestPass1!", config.passwordEncoder().encode("TestPass1!")));
        assertNotNull(config.jwtDecoder("404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970"));
        assertNotNull(config.authenticationProvider());

        var details = config.userDetailsService().loadUserByUsername("u@test.com");
        assertEquals("u@test.com", details.getUsername());
        assertTrue(details.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_RECRUITER")));
        assertThrows(org.springframework.security.core.userdetails.UsernameNotFoundException.class,
                () -> config.userDetailsService().loadUserByUsername("missing@test.com"));
    }
}
