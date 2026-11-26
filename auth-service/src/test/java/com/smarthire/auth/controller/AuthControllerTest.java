package com.smarthire.auth.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthire.auth.dto.*;
import com.smarthire.auth.entity.Role;
import com.smarthire.auth.exception.GlobalExceptionHandler;
import com.smarthire.auth.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private MockMvc mockMvc;

    @Mock
    private AuthService authService;

    @InjectMocks
    private AuthController authController;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(authController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("POST /api/auth/register should return 201 Created on valid request")
    void testRegisterSuccess() throws Exception {
        RegisterRequest req = new RegisterRequest(
                "candidate@test.com",
                "Password123!",
                "Jane",
                "Doe",
                Role.CANDIDATE
        );

        AuthResponse resp = AuthResponse.of(
                "mock_access_jwt",
                "mock_refresh_token",
                900000L,
                UUID.randomUUID(),
                "candidate@test.com",
                "CANDIDATE"
        );

        when(authService.register(any(RegisterRequest.class))).thenReturn(resp);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").value("mock_access_jwt"))
                .andExpect(jsonPath("$.email").value("candidate@test.com"))
                .andExpect(jsonPath("$.role").value("CANDIDATE"));

        verify(authService, times(1)).register(any(RegisterRequest.class));
    }

    @Test
    @DisplayName("POST /api/auth/register should return 400 Bad Request on duplicate email")
    void testRegisterDuplicateEmail() throws Exception {
        RegisterRequest req = new RegisterRequest(
                "exists@test.com",
                "Password123!",
                "Jane",
                "Doe",
                Role.CANDIDATE
        );

        when(authService.register(any(RegisterRequest.class)))
                .thenThrow(new IllegalArgumentException("User with email exists@test.com already exists"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("User with email exists@test.com already exists"));
    }

    @Test
    @DisplayName("POST /api/auth/login should return 200 OK with JWT tokens")
    void testLoginSuccess() throws Exception {
        LoginRequest req = new LoginRequest("user@test.com", "Password123!");
        AuthResponse resp = AuthResponse.of(
                "jwt_access_token",
                "refresh_token_val",
                900000L,
                UUID.randomUUID(),
                "user@test.com",
                "RECRUITER"
        );

        when(authService.login(any(LoginRequest.class), any(), any())).thenReturn(resp);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("jwt_access_token"))
                .andExpect(jsonPath("$.role").value("RECRUITER"));
    }

    @Test
    @DisplayName("POST /api/auth/login should return 401 Unauthorized on bad credentials")
    void testLoginBadCredentials() throws Exception {
        LoginRequest req = new LoginRequest("user@test.com", "WrongPassword!");

        when(authService.login(any(LoginRequest.class), any(), any()))
                .thenThrow(new BadCredentialsException("Invalid email or password"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    @DisplayName("POST /api/auth/login should return 429 Too Many Requests when account is locked")
    void testLoginAccountLocked() throws Exception {
        LoginRequest req = new LoginRequest("locked@test.com", "Password123!");

        when(authService.login(any(LoginRequest.class), any(), any()))
                .thenThrow(new IllegalStateException("Account temporarily locked due to excessive failed attempts. Try again in 15 minutes."));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.message").value(containsString("Account temporarily locked")));
    }

    @Test
    @DisplayName("POST /api/auth/refresh should return 200 OK with rotated tokens")
    void testRefreshSuccess() throws Exception {
        RefreshRequest req = new RefreshRequest("valid_refresh_token");
        AuthResponse resp = AuthResponse.of(
                "new_access_token",
                "new_refresh_token",
                900000L,
                UUID.randomUUID(),
                "candidate@test.com",
                "CANDIDATE"
        );

        when(authService.refresh(any(RefreshRequest.class))).thenReturn(resp);

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new_access_token"))
                .andExpect(jsonPath("$.refreshToken").value("new_refresh_token"));
    }

    @Test
    @DisplayName("POST /api/auth/logout should return 204 No Content")
    void testLogoutSuccess() throws Exception {
        UUID userId = UUID.randomUUID();

        doNothing().when(authService).logout(anyString(), any(UUID.class));

        mockMvc.perform(post("/api/auth/logout")
                        .header("Authorization", "Bearer sample_token")
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isNoContent());

        verify(authService, times(1)).logout(eq("Bearer sample_token"), eq(userId));
    }

    @Test
    @DisplayName("GET /api/auth/me should return UserDto profile")
    void testGetProfileSuccess() throws Exception {
        UUID userId = UUID.randomUUID();
        UserDto userDto = new UserDto(
                userId,
                "profile@test.com",
                "Alice",
                "Smith",
                Role.RECRUITER,
                UUID.randomUUID(),
                true,
                Instant.now()
        );

        when(authService.getUserProfile(userId)).thenReturn(userDto);

        mockMvc.perform(get("/api/auth/me")
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("profile@test.com"))
                .andExpect(jsonPath("$.firstName").value("Alice"))
                .andExpect(jsonPath("$.role").value("RECRUITER"));
    }
}
