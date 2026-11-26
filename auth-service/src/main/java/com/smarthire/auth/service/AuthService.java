package com.smarthire.auth.service;

import com.smarthire.auth.dto.*;
import com.smarthire.auth.entity.*;
import com.smarthire.auth.repository.*;
import com.smarthire.auth.security.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * ====================================================================================
 * ARCHITECTURAL PATTERN: AUTHENTICATION & IDENTITY LIFECYCLE MANAGEMENT
 * ====================================================================================
 * 
 * 1. REFRESH TOKEN ROTATION (RTR):
 *    - Purpose: Defends against Refresh Token theft.
 *    - Mechanism: When a client presents a valid refresh token, it is immediately revoked
 *      (token.setRevoked(true)) and a brand new refresh token + access token pair is issued.
 *    - Attack Mitigation: If an attacker steals a refresh token and uses it, either the legitimate
 *      user or attacker will attempt to reuse the revoked token, immediately triggering token invalidation.
 *
 * 2. DISTRIBUTED BRUTE-FORCE RATE LIMITING (Redis Token Bucket / Counter):
 *    - Purpose: Protects against credential stuffing and brute-force dictionary attacks.
 *    - Mechanism: Failed login attempts are incremented in Redis (key: "login:attempts:{email}")
 *      with a 15-minute sliding TTL. If failed attempts reach MAX_FAILED_ATTEMPTS (5), the account
 *      is locked for 15 minutes before reaching PostgreSQL, protecting database connection pools.
 *
 * 3. TOKEN BLACKLISTING PATTERN (Stateless Logout):
 *    - Purpose: Immediate revocation of short-lived JWT access tokens upon logout.
 *    - Mechanism: Access tokens are stored in Redis under "blacklist:{token}" with TTL matching
 *      the token remaining lifetime (15 mins). Downstream services/gateway verify this key.
 *
 * 4. AUDIT LOGGING PATTERN:
 *    - Purpose: Security compliance, non-repudiation, and intrusion detection.
 *    - Mechanism: Every login attempt (successful or failed) records IP, User-Agent, and timestamp
 *      into the immutable `login_audits` table.
 * ====================================================================================
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final LoginAuditRepository loginAuditRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuthenticationManager authenticationManager;
    private final StringRedisTemplate redisTemplate;

    private static final String FAILED_ATTEMPTS_PREFIX = "login:attempts:";
    private static final int MAX_FAILED_ATTEMPTS = 5;

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        // Prevent privilege escalation via self-signup; admins must be provisioned out-of-band.
        if (req.role() == Role.ADMIN) {
            throw new SecurityException("Self-registration with ADMIN role is not permitted");
        }
        String normalizedEmail = req.email().trim().toLowerCase();
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException("User with email " + normalizedEmail + " already exists");
        }

        User user = User.builder()
                .email(normalizedEmail)
                .password(passwordEncoder.encode(req.password()))
                .firstName(req.firstName())
                .lastName(req.lastName())
                .role(req.role())
                .enabled(true)
                .accountNonLocked(true)
                .build();

        user = userRepository.save(user);

        String accessToken = jwtTokenProvider.generateAccessToken(user);
        RefreshToken refreshToken = createRefreshToken(user);

        log.info("Registered user: id={}, email={}, role={}", user.getId(), user.getEmail(), user.getRole());

        return AuthResponse.of(
                accessToken,
                refreshToken.getToken(),
                jwtTokenProvider.getAccessTokenExpirationMs(),
                user.getId(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    // Never roll back the transaction on BadCredentialsException so failed LoginAudit rows commit for intrusion forensics.
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthResponse login(LoginRequest req, String ipAddress, String userAgent) {
        String normalizedEmail = req.email().trim().toLowerCase();
        // Check Redis brute-force counter before hitting DB or BCrypt to shield CPU and Hikari pool under credential stuffing.
        checkRateLimit(normalizedEmail);

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(normalizedEmail, req.password())
            );
        } catch (BadCredentialsException e) {
            recordFailedAttempt(normalizedEmail);
            auditLogin(null, normalizedEmail, ipAddress, userAgent, false, "Invalid credentials");
            throw new BadCredentialsException("Invalid email or password");
        }

        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new IllegalStateException("User authenticated but not found in database"));

        clearFailedAttempts(normalizedEmail);
        auditLogin(user.getId(), user.getEmail(), ipAddress, userAgent, true, "Success");

        String accessToken = jwtTokenProvider.generateAccessToken(user);
        RefreshToken refreshToken = createRefreshToken(user);

        return AuthResponse.of(
                accessToken,
                refreshToken.getToken(),
                jwtTokenProvider.getAccessTokenExpirationMs(),
                user.getId(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    // Commit token-family revocation when a revoked token replay is attempted instead of rolling it back on exception.
    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public AuthResponse refresh(RefreshRequest req) {
        RefreshToken token = refreshTokenRepository.findByToken(req.refreshToken())
                .orElseThrow(() -> new IllegalArgumentException("Invalid refresh token"));

        if (token.isRevoked()) {
            // RTR reuse detection: invalidate all tokens for this user if an already-rotated token is replayed.
            if (token.getUserId() != null) {
                refreshTokenRepository.revokeAllByUserId(token.getUserId());
            }
            throw new IllegalArgumentException("Refresh token is expired or revoked");
        }
        if (token.getExpiresAt().isBefore(Instant.now())) {
            throw new IllegalArgumentException("Refresh token is expired or revoked");
        }

        User user = userRepository.findById(token.getUserId())
                .orElseThrow(() -> new IllegalStateException("User not found for refresh token"));
        // Re-verify live account status on refresh so suspended users cannot mint fresh access tokens during the 7-day refresh window.
        if (!user.isEnabled() || !user.isAccountNonLocked()) {
            throw new SecurityException("Account is disabled or locked");
        }

        // Refresh Token Rotation: Revoke old, issue new so stolen single-use refresh tokens cannot be replayed silently.
        token.setRevoked(true);
        refreshTokenRepository.save(token);

        RefreshToken newRefreshToken = createRefreshToken(user);
        String newAccessToken = jwtTokenProvider.generateAccessToken(user);

        return AuthResponse.of(
                newAccessToken,
                newRefreshToken.getToken(),
                jwtTokenProvider.getAccessTokenExpirationMs(),
                user.getId(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    @Transactional
    public void logout(String accessToken, UUID userId) {
        if (accessToken != null && accessToken.startsWith("Bearer ")) {
            String token = accessToken.substring(7);
            // Blacklist for the remaining max access-token TTL so Redis memory stays bounded via automatic expiration.
            redisTemplate.opsForValue().set(
                    "blacklist:" + token,
                    "revoked",
                    Duration.ofMillis(jwtTokenProvider.getAccessTokenExpirationMs())
            );
        }
        if (userId != null) {
            refreshTokenRepository.revokeAllByUserId(userId);
        }
    }

    // Read-only transaction skips Hibernate dirty checking and enables faster read throughput.
    @Transactional(readOnly = true)
    public UserDto getUserProfile(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        return new UserDto(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getRole(),
                user.getCompanyId(),
                user.isEnabled(),
                user.getCreatedAt()
        );
    }

    /**
     * Periodically prunes expired refresh tokens so index scans stay O(log N) as user count grows.
     */
    @Scheduled(cron = "0 0 * * * *")
    @Transactional
    public void purgeExpiredRefreshTokens() {
        refreshTokenRepository.deleteExpiredTokens(Instant.now());
    }

    private RefreshToken createRefreshToken(User user) {
        RefreshToken refreshToken = RefreshToken.builder()
                .userId(user.getId())
                .token(UUID.randomUUID() + "-" + UUID.randomUUID())
                .expiresAt(Instant.now().plus(Duration.ofDays(7)))
                .revoked(false)
                .build();
        return refreshTokenRepository.save(refreshToken);
    }

    private void checkRateLimit(String email) {
        String count = redisTemplate.opsForValue().get(FAILED_ATTEMPTS_PREFIX + email);
        if (count != null) {
            try {
                if (Integer.parseInt(count) >= MAX_FAILED_ATTEMPTS) {
                    throw new IllegalStateException("Account temporarily locked due to excessive failed attempts. Try again in 15 minutes.");
                }
            } catch (NumberFormatException ignored) {
                redisTemplate.delete(FAILED_ATTEMPTS_PREFIX + email);
            }
        }
    }

    private void recordFailedAttempt(String email) {
        String key = FAILED_ATTEMPTS_PREFIX + email;
        Long attempts = redisTemplate.opsForValue().increment(key);
        Long ttl = redisTemplate.getExpire(key);
        // Ensure TTL is always set on first failure or recovered if a prior increment crashed before expiring.
        if ((attempts != null && attempts == 1) || (ttl != null && ttl < 0)) {
            redisTemplate.expire(key, Duration.ofMinutes(15));
        }
    }

    private void clearFailedAttempts(String email) {
        redisTemplate.delete(FAILED_ATTEMPTS_PREFIX + email);
    }

    private void auditLogin(UUID userId, String email, String ip, String ua, boolean success, String reason) {
        String safeIp = (ip != null && ip.length() > 64) ? ip.substring(0, 64) : ip;
        String safeUa = (ua != null && ua.length() > 280) ? ua.substring(0, 280) : ua;
        LoginAudit audit = LoginAudit.builder()
                .userId(userId)
                .email(email)
                .ipAddress(safeIp)
                .userAgent(safeUa)
                .success(success)
                .reason(reason)
                .build();
        loginAuditRepository.save(audit);
    }
}
