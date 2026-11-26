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
    @DisplayName("Security: Reject self-registration with ADMIN role")
    void testRegisterAdminForbidden() {
        RegisterRequest request = new RegisterRequest(
                "hacker@test.com",
                "Password123!",
                "Bad",
                "Actor",
                Role.ADMIN
        );

        assertThrows(SecurityException.class, () -> authService.register(request));
        verify(userRepository, never()).save(any());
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

    @Test
    @DisplayName("Should authenticate valid user, clear failed attempts, audit login, and issue tokens")
    void testLoginSuccess() {
        UUID userId = UUID.randomUUID();
        User user = User.builder()
                .id(userId)
                .email("alex@test.com")
                .role(Role.RECRUITER)
                .build();

        when(valueOperations.get("login:attempts:alex@test.com")).thenReturn(null);
        when(userRepository.findByEmail("alex@test.com")).thenReturn(Optional.of(user));
        when(jwtTokenProvider.generateAccessToken(user)).thenReturn("jwt_access");
        when(jwtTokenProvider.getAccessTokenExpirationMs()).thenReturn(900000L);
        when(refreshTokenRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        AuthResponse response = authService.login(new LoginRequest("  Alex@Test.com ", "Pass123!"), "10.0.0.1", "Mozilla");

        assertEquals("jwt_access", response.accessToken());
        verify(redisTemplate, times(1)).delete("login:attempts:alex@test.com");
        verify(loginAuditRepository, times(1)).save(argThat(a -> a.isSuccess() && a.getIpAddress().equals("10.0.0.1")));
    }

    @Test
    @DisplayName("Should record failed attempt in Redis and save failed LoginAudit on BadCredentialsException")
    void testLoginBadCredentials() {
        when(valueOperations.get("login:attempts:user@test.com")).thenReturn("0");
        when(authenticationManager.authenticate(any())).thenThrow(
                new org.springframework.security.authentication.BadCredentialsException("bad"));
        when(valueOperations.increment("login:attempts:user@test.com")).thenReturn(1L);

        assertThrows(org.springframework.security.authentication.BadCredentialsException.class,
                () -> authService.login(new LoginRequest("user@test.com", "wrong"), "1.2.3.4", "curl"));

        verify(redisTemplate, times(1)).expire(eq("login:attempts:user@test.com"), any());
        verify(loginAuditRepository, times(1)).save(argThat(a -> !a.isSuccess()));
    }

    @Test
    @DisplayName("Should blacklist JWT in Redis and revoke all user refresh tokens on logout")
    void testLogoutBlacklistsAndRevokes() {
        UUID userId = UUID.randomUUID();
        when(jwtTokenProvider.getAccessTokenExpirationMs()).thenReturn(900000L);

        authService.logout("Bearer my_secret_jwt", userId);

        verify(valueOperations, times(1)).set(eq("blacklist:my_secret_jwt"), eq("revoked"), any());
        verify(refreshTokenRepository, times(1)).revokeAllByUserId(userId);
    }

    @Test
    @DisplayName("Should retrieve UserDto profile or throw IllegalArgumentException when missing")
    void testGetUserProfile() {
        UUID userId = UUID.randomUUID();
        User user = User.builder()
                .id(userId)
                .email("me@test.com")
                .firstName("Me")
                .lastName("User")
                .role(Role.CANDIDATE)
                .enabled(true)
                .build();

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        UserDto dto = authService.getUserProfile(userId);
        assertEquals("me@test.com", dto.email());

        UUID missingId = UUID.randomUUID();
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> authService.getUserProfile(missingId));
    }

    @Test
    @DisplayName("CR-015: Replay of already-revoked refresh token revokes entire user token family")
    void testRefreshRevokedToken() {
        UUID userId = UUID.randomUUID();
        RefreshToken revoked = RefreshToken.builder()
                .userId(userId)
                .token("revoked_tok")
                .revoked(true)
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        when(refreshTokenRepository.findByToken("revoked_tok")).thenReturn(Optional.of(revoked));

        assertThrows(IllegalArgumentException.class, () -> authService.refresh(new RefreshRequest("revoked_tok")));
        verify(refreshTokenRepository, times(1)).revokeAllByUserId(userId);
    }

    @Test
    @DisplayName("Hardening: Reject refresh token for disabled or locked account")
    void testRefreshDisabledUserRejected() {
        UUID userId = UUID.randomUUID();
        RefreshToken validToken = RefreshToken.builder()
                .userId(userId)
                .token("valid_tok")
                .revoked(false)
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        User disabledUser = User.builder()
                .id(userId)
                .email("disabled@test.com")
                .enabled(false)
                .accountNonLocked(true)
                .build();

        when(refreshTokenRepository.findByToken("valid_tok")).thenReturn(Optional.of(validToken));
        when(userRepository.findById(userId)).thenReturn(Optional.of(disabledUser));

        assertThrows(SecurityException.class, () -> authService.refresh(new RefreshRequest("valid_tok")));
    }

    @Test
    @DisplayName("Hardening: Truncate oversized User-Agent and survive corrupted Redis rate counter")
    void testLoginCorruptedCounterAndLongUa() {
        UUID userId = UUID.randomUUID();
        User user = User.builder().id(userId).email("safe@test.com").role(Role.CANDIDATE).build();
        when(valueOperations.get("login:attempts:safe@test.com")).thenReturn("not-a-number");
        when(userRepository.findByEmail("safe@test.com")).thenReturn(Optional.of(user));
        when(jwtTokenProvider.generateAccessToken(user)).thenReturn("tok");
        when(jwtTokenProvider.getAccessTokenExpirationMs()).thenReturn(900000L);
        when(refreshTokenRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        String hugeUa = "A".repeat(500);
        AuthResponse res = authService.login(new LoginRequest("safe@test.com", "Pass123!"), "127.0.0.1", hugeUa);

        assertEquals("tok", res.accessToken());
        verify(loginAuditRepository, times(1)).save(argThat(a -> a.getUserAgent().length() <= 280));
    }

    @Test
    @DisplayName("Scalability: Scheduled token cleanup purges expired refresh tokens")
    void testPurgeExpiredRefreshTokens() {
        authService.purgeExpiredRefreshTokens();
        verify(refreshTokenRepository, times(1)).deleteExpiredTokens(any(Instant.class));
    }
}
