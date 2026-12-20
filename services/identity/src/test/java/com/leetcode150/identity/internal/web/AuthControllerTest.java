package com.leetcode150.identity.internal.web;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.leetcode150.identity.api.AuthResponse;
import com.leetcode150.identity.api.LoginRequest;
import com.leetcode150.identity.api.RefreshRequest;
import com.leetcode150.identity.api.RegisterRequest;
import com.leetcode150.identity.api.RegistrationResult;
import com.leetcode150.identity.internal.AuthException;
import com.leetcode150.identity.internal.AuthService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthControllerTest {

    private AuthService authService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        authService = mock(AuthService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(authService)).build();
    }

    @Test
    void registerReturnsCreatedWithUserIdAndEmail() throws Exception {
        UUID userId = UUID.randomUUID();
        when(authService.register(any(RegisterRequest.class)))
                .thenReturn(new RegistrationResult(userId, "user@example.com"));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","displayName":"User","password":"password123"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.email").value("user@example.com"));

        verify(authService).register(any(RegisterRequest.class));
    }

    @Test
    void registerRejectsInvalidPayload() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"not-an-email","displayName":"","password":"short"}"""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void loginInvalidCredentialsMapsToUnauthorized() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenThrow(AuthException.invalidCredentials());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","password":"password123"}"""))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    @Test
    void loginUnverifiedEmailMapsToForbidden() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenThrow(AuthException.emailNotVerified());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","password":"password123"}"""))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void loginLockedAccountMapsToLocked() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenThrow(AuthException.accountLocked());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","password":"password123"}"""))
                .andExpect(status().is(423))
                .andExpect(jsonPath("$.status").value(423));
    }

    @Test
    void loginDependencyOutageMapsToServiceUnavailable() throws Exception {
        when(authService.login(any(LoginRequest.class)))
                .thenThrow(AuthException.serviceUnavailable(new RuntimeException("down")));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","password":"password123"}"""))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    void registerDuplicateEmailMapsToConflict() throws Exception {
        when(authService.register(any(RegisterRequest.class))).thenThrow(AuthException.emailTaken());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"user@example.com","displayName":"User","password":"password123"}"""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void refreshInvalidTokenMapsToUnauthorized() throws Exception {
        when(authService.refresh(any(RefreshRequest.class))).thenThrow(AuthException.invalidRefreshToken());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refreshToken":"nope"}"""))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void refreshReturnsAuthResponse() throws Exception {
        UUID userId = UUID.randomUUID();
        when(authService.refresh(any(RefreshRequest.class))).thenReturn(new AuthResponse(
                userId, "user@example.com", "User", "access", "refresh", "Bearer", 900L, Set.of("FREE_USER")));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refreshToken":"rt-1"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.roles[0]").value("FREE_USER"));
    }

    @Test
    void verifyEmailReturnsNoContent() throws Exception {
        mockMvc.perform(post("/api/v1/auth/verify-email").param("token", "tok123"))
                .andExpect(status().isNoContent());

        verify(authService).verifyEmail("tok123");
    }
}