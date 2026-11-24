package com.smarthire.auth.service;

import com.smarthire.auth.dto.*;
import com.smarthire.auth.entity.*;
import com.smarthire.auth.repository.*;
import com.smarthire.auth.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private LoginAuditRepository loginAuditRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private AuthService authService;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    @Test
    @DisplayName("Should successfully register a new user and generate access and refresh tokens")
    void testRegisterSuccess() {
        RegisterRequest request = new RegisterRequest(
                "candidate@test.com",
                "Password123!",
                "Alex",
                "Developer",
                Role.CANDIDATE
        );

        when(userRepository.existsByEmail("candidate@test.com")).thenReturn(false);
        when(passwordEncoder.encode("Password123!")).thenReturn("encoded_pass");

        UUID generatedId = UUID.randomUUID();
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User u = invocation.getArgument(0);
            u.setId(generatedId);
            return u;
        });

        when(jwtTokenProvider.generateAccessToken(any(User.class))).thenReturn("access_token_jwt");
        when(jwtTokenProvider.getAccessTokenExpirationMs()).thenReturn(900000L);

        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AuthResponse response = authService.register(request);

        assertNotNull(response);
        assertEquals("access_token_jwt", response.accessToken());
        assertEquals("candidate@test.com", response.email());
        assertEquals("CANDIDATE", response.role());
        verify(userRepository, times(1)).save(any(User.class));
        verify(refreshTokenRepository, times(1)).save(any(RefreshToken.class));
    }

    @Test
    @DisplayName("Should throw IllegalArgumentException when registering an email that already exists")
    void testRegisterDuplicateEmail() {
        RegisterRequest request = new RegisterRequest(
                "existing@test.com",
                "Password123!",
                "John",
                "Doe",
                Role.RECRUITER
        );

        when(userRepository.existsByEmail("existing@test.com")).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> authService.register(request));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("Should rotate refresh token on valid refresh request")
    void testRefreshTokenRotation() {
        UUID userId = UUID.randomUUID();
        String oldTokenString = "old_valid_token";

        RefreshToken existingToken = RefreshToken.builder()
                .userId(userId)
                .token(oldTokenString)
                .expiresAt(Instant.now().plusSeconds(3600))
                .revoked(false)
                .build();

        User user = User.builder()
                .id(userId)
                .email("user@test.com")
                .role(Role.CANDIDATE)
                .build();

        when(refreshTokenRepository.findByToken(oldTokenString)).thenReturn(Optional.of(existingToken));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(jwtTokenProvider.generateAccessToken(user)).thenReturn("new_access_token");
        when(jwtTokenProvider.getAccessTokenExpirationMs()).thenReturn(900000L);
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AuthResponse response = authService.refresh(new RefreshRequest(oldTokenString));

        assertNotNull(response);
        assertEquals("new_access_token", response.accessToken());
        assertTrue(existingToken.isRevoked(), "Old refresh token must be revoked (Refresh Token Rotation)");
        verify(refreshTokenRepository, times(2)).save(any(RefreshToken.class));
    }

    @Test
    @DisplayName("Should enforce brute-force rate limit lockout after maximum failed login attempts")
    void testLoginAccountLockout() {
        when(valueOperations.get(anyString())).thenReturn("5"); // 5 failed attempts recorded in Redis

        LoginRequest request = new LoginRequest("locked@test.com", "any_password");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> authService.login(request, "127.0.0.1", "JUnit"));

        assertTrue(ex.getMessage().contains("Account temporarily locked"));
        verify(authenticationManager, never()).authenticate(any());
    }
}
