package com.leetcode150.identity.internal;

import java.security.KeyPair;
import java.security.interfaces.RSAPrivateKey;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.slf4j.MDC;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.leetcode150.common.events.DomainEvent;
import com.leetcode150.common.events.OutboxEventWriter;
import com.leetcode150.common.events.UserRegisteredEvent;
import com.leetcode150.common.web.CorrelationIds;
import com.leetcode150.identity.api.AuthResponse;
import com.leetcode150.identity.api.LoginRequest;
import com.leetcode150.identity.api.RefreshRequest;
import com.leetcode150.identity.api.RegisterRequest;
import com.leetcode150.identity.api.RegistrationResult;
import com.leetcode150.identity.internal.jwt.JwtSigningKey;
import com.leetcode150.identity.internal.jwt.JwtSigningKeyResolver;
import com.leetcode150.identity.internal.rbac.UserRoleClient;
import com.leetcode150.identity.internal.rbac.UserRoleClientException;
import com.leetcode150.identity.internal.rbac.UserRoleSnapshot;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private static final String EMAIL = "user@example.com";
    private static final String PASSWORD = "password123";
    private static final String PASSWORD_HASH = "$argon2id$hash";

    private UserRepository userRepository;
    private CredentialRepository credentialRepository;
    private RefreshTokenRepository refreshTokenRepository;
    private EmailVerificationRepository emailVerificationRepository;
    private LoginAttemptRepository loginAttemptRepository;
    private RedisRefreshTokenStore refreshTokenStore;
    private PasswordEncoder passwordEncoder;
    private EmailSender emailSender;
    private UserRoleClient userRoleClient;
    private OutboxEventWriter outboxEventWriter;
    private JwtSigningKey signingKey;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        credentialRepository = mock(CredentialRepository.class);
        refreshTokenRepository = mock(RefreshTokenRepository.class);
        emailVerificationRepository = mock(EmailVerificationRepository.class);
        loginAttemptRepository = mock(LoginAttemptRepository.class);
        refreshTokenStore = mock(RedisRefreshTokenStore.class);
        passwordEncoder = mock(PasswordEncoder.class);
        emailSender = mock(EmailSender.class);
        userRoleClient = mock(UserRoleClient.class);
        outboxEventWriter = mock(OutboxEventWriter.class);

        KeyPair keyPair = JwtSigningKey.generateRsaKeyPair();
        String encodedKey = JwtSigningKey.toBase64((RSAPrivateKey) keyPair.getPrivate());
        signingKey = JwtSigningKey.fromBase64(encodedKey, "test-key-id");

        JwtSigningKeyResolver signingKeyResolver = mock(JwtSigningKeyResolver.class);
        when(signingKeyResolver.key()).thenReturn(signingKey);
        JwtProperties jwtProperties =
                new JwtProperties("https://identity.test", Duration.ofMinutes(15), Duration.ofDays(7));
        TokenService tokenService = new TokenService(jwtProperties, signingKeyResolver);

        authService = new AuthService(userRepository, credentialRepository, refreshTokenRepository,
                emailVerificationRepository, loginAttemptRepository, refreshTokenStore,
                passwordEncoder, tokenService, emailSender, userRoleClient,
                new LockoutProperties(5, Duration.ofMinutes(15)), jwtProperties, outboxEventWriter);
    }

    private UserEntity activeUser(UUID id) {
        UserEntity user = UserEntity.pendingVerification(id, EMAIL, "User");
        user.markEmailVerified();
        return user;
    }

    private void stubRoles(UUID userId) {
        when(userRoleClient.fetchRoles(userId))
                .thenReturn(new UserRoleSnapshot(Set.of("FREE_USER"), Set.of("PROBLEM_VIEW")));
    }

    @Test
    void registerAssignsRoleBeforePersistingUserAndSendsVerificationEmail() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(passwordEncoder.encode(PASSWORD)).thenReturn(PASSWORD_HASH);
        MDC.put(CorrelationIds.MDC_KEY, "cid-register-test");
        try {
            RegistrationResult result = authService.register(
                    new RegisterRequest("User@Example.com", "User", PASSWORD));

            assertNotNull(result.userId());
            assertEquals(EMAIL, result.email());

            ArgumentCaptor<UserEntity> userCaptor = ArgumentCaptor.forClass(UserEntity.class);
            ArgumentCaptor<CredentialEntity> credentialCaptor = ArgumentCaptor.forClass(CredentialEntity.class);
            ArgumentCaptor<EmailVerificationEntity> verificationCaptor =
                    ArgumentCaptor.forClass(EmailVerificationEntity.class);
            ArgumentCaptor<String> tokenCaptor = ArgumentCaptor.forClass(String.class);

            InOrder inOrder = inOrder(userRoleClient, userRepository, credentialRepository,
                    emailVerificationRepository, emailSender, outboxEventWriter);
            inOrder.verify(userRoleClient).assignDefaultRole(result.userId());
            inOrder.verify(userRepository).save(userCaptor.capture());
            inOrder.verify(credentialRepository).save(credentialCaptor.capture());
            inOrder.verify(emailVerificationRepository).save(verificationCaptor.capture());
            inOrder.verify(emailSender).sendVerificationEmail(eq(EMAIL), eq("User"), tokenCaptor.capture());

            UserEntity savedUser = userCaptor.getValue();
            assertEquals(result.userId(), savedUser.getId());
            assertEquals(UserStatus.PENDING_VERIFICATION, savedUser.getStatus());

            CredentialEntity savedCredential = credentialCaptor.getValue();
            assertEquals(result.userId(), savedCredential.getUserId());
            assertEquals(PASSWORD_HASH, savedCredential.getPasswordHash());

            EmailVerificationEntity savedVerification = verificationCaptor.getValue();
            assertEquals(result.userId(), savedVerification.getUserId());
            assertNotEquals(tokenCaptor.getValue(), savedVerification.getTokenHash());
            assertEquals(TokenService.sha256Hex(tokenCaptor.getValue()), savedVerification.getTokenHash());
            assertTrue(savedVerification.getConsumedAt() == null);

            ArgumentCaptor<DomainEvent> eventCaptor = ArgumentCaptor.forClass(DomainEvent.class);
            inOrder.verify(outboxEventWriter).write(eventCaptor.capture());
            DomainEvent event = eventCaptor.getValue();
            assertInstanceOf(UserRegisteredEvent.class, event);
            UserRegisteredEvent registered = (UserRegisteredEvent) event;
            assertEquals(result.userId(), registered.userId());
            assertEquals(EMAIL, registered.email());
            assertEquals("User", registered.displayName());
            assertEquals("cid-register-test", registered.correlationId());
        }
        finally {
            MDC.remove(CorrelationIds.MDC_KEY);
        }
    }

    @Test
    void registerWritesOutboxEventWithFreshCorrelationIdWhenNoneInMdc() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(passwordEncoder.encode(PASSWORD)).thenReturn(PASSWORD_HASH);
        MDC.remove(CorrelationIds.MDC_KEY);

        RegistrationResult result = authService.register(new RegisterRequest(EMAIL, "User", PASSWORD));

        ArgumentCaptor<DomainEvent> eventCaptor = ArgumentCaptor.forClass(DomainEvent.class);
        verify(outboxEventWriter).write(eventCaptor.capture());
        UserRegisteredEvent registered = assertInstanceOf(UserRegisteredEvent.class, eventCaptor.getValue());
        assertEquals(result.userId(), registered.userId());
        assertFalse(registered.correlationId().isBlank());
    }

    @Test
    void registerRejectsDuplicateEmail() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(activeUser(UUID.randomUUID())));

        AuthException exception = assertThrows(AuthException.class, () -> authService.register(
                new RegisterRequest(EMAIL, "User", PASSWORD)));

        assertEquals(AuthException.Kind.EMAIL_TAKEN, exception.getKind());
        verifyNoInteractions(userRoleClient);
        verify(userRepository, never()).save(any(UserEntity.class));
        verifyNoInteractions(emailSender);
        verifyNoInteractions(outboxEventWriter);
    }

    @Test
    void registerFailsClosedWhenUserRoleServiceIsUnavailable() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        org.mockito.Mockito.doThrow(new UserRoleClientException("down", null))
                .when(userRoleClient).assignDefaultRole(any(UUID.class));

        AuthException exception = assertThrows(AuthException.class, () -> authService.register(
                new RegisterRequest(EMAIL, "User", PASSWORD)));

        assertEquals(AuthException.Kind.SERVICE_UNAVAILABLE, exception.getKind());
        verify(userRepository, never()).save(any(UserEntity.class));
        verifyNoInteractions(emailSender);
        verifyNoInteractions(outboxEventWriter);
    }

    @Test
    void loginIssuesVerifiableAccessTokenAndStoresRefreshToken() throws Exception {
        UUID userId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(credentialRepository.findByUserId(userId))
                .thenReturn(Optional.of(CredentialEntity.of(userId, PASSWORD_HASH)));
        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH)).thenReturn(true);
        when(loginAttemptRepository.countRecentFailures(eq(EMAIL), any(Instant.class))).thenReturn(0L);
        stubRoles(userId);

        AuthResponse response = authService.login(new LoginRequest(EMAIL, PASSWORD));

        assertEquals(userId, response.userId());
        assertEquals(EMAIL, response.email());
        assertEquals("Bearer", response.tokenType());
        assertEquals(900L, response.expiresInSeconds());
        assertEquals(Set.of("FREE_USER"), response.roles());
        assertEquals(UserStatus.ACTIVE, user.getStatus());

        SignedJWT jwt = SignedJWT.parse(response.accessToken());
        assertEquals("test-key-id", jwt.getHeader().getKeyID());
        assertTrue(jwt.verify(new RSASSAVerifier(signingKey.publicKey())));
        JWTClaimsSet claims = jwt.getJWTClaimsSet();
        assertEquals(userId.toString(), claims.getSubject());
        assertEquals("https://identity.test", claims.getIssuer());
        assertEquals(EMAIL, claims.getStringClaim("email"));
        assertEquals(List.of("FREE_USER"), claims.getStringListClaim("roles"));
        assertEquals(List.of("PROBLEM_VIEW"), claims.getStringListClaim("permissions"));

        String refreshTokenHash = TokenService.sha256Hex(response.refreshToken());
        ArgumentCaptor<RefreshTokenEntity> tokenCaptor = ArgumentCaptor.forClass(RefreshTokenEntity.class);
        verify(refreshTokenRepository).save(tokenCaptor.capture());
        assertEquals(userId, tokenCaptor.getValue().getUserId());
        assertEquals(refreshTokenHash, tokenCaptor.getValue().getTokenHash());
        assertNull(tokenCaptor.getValue().getRotatedFrom());
        verify(refreshTokenStore).store(refreshTokenHash, userId, Duration.ofDays(7));
        verify(loginAttemptRepository).save(any(LoginAttemptEntity.class));
    }

    @Test
    void loginWithUnknownEmailIsInvalidCredentialsAndRecordsFailure() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        AuthException exception = assertThrows(AuthException.class,
                () -> authService.login(new LoginRequest(EMAIL, PASSWORD)));

        assertEquals(AuthException.Kind.INVALID_CREDENTIALS, exception.getKind());
        verify(loginAttemptRepository).save(any(LoginAttemptEntity.class));
    }

    @Test
    void loginWithoutVerifiedEmailIsRejected() {
        UserEntity user = UserEntity.pendingVerification(UUID.randomUUID(), EMAIL, "User");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        AuthException exception = assertThrows(AuthException.class,
                () -> authService.login(new LoginRequest(EMAIL, PASSWORD)));

        assertEquals(AuthException.Kind.EMAIL_NOT_VERIFIED, exception.getKind());
    }

    @Test
    void loginWhileLockedIsRejected() {
        UserEntity user = activeUser(UUID.randomUUID());
        user.lockUntil(Instant.now().plusSeconds(60));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        AuthException exception = assertThrows(AuthException.class,
                () -> authService.login(new LoginRequest(EMAIL, PASSWORD)));

        assertEquals(AuthException.Kind.ACCOUNT_LOCKED, exception.getKind());
    }

    @Test
    void loginUnlocksExpiredLockAndSucceeds() {
        UUID userId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        user.lockUntil(Instant.now().minusSeconds(60));
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(credentialRepository.findByUserId(userId))
                .thenReturn(Optional.of(CredentialEntity.of(userId, PASSWORD_HASH)));
        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH)).thenReturn(true);
        stubRoles(userId);

        AuthResponse response = authService.login(new LoginRequest(EMAIL, PASSWORD));

        assertNotNull(response.accessToken());
        assertNull(user.getLockedUntil());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
    }

    @Test
    void loginWithWrongPasswordRecordsFailureWithoutLocking() {
        UUID userId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(credentialRepository.findByUserId(userId))
                .thenReturn(Optional.of(CredentialEntity.of(userId, PASSWORD_HASH)));
        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH)).thenReturn(false);
        when(loginAttemptRepository.countRecentFailures(eq(EMAIL), any(Instant.class))).thenReturn(3L);

        AuthException exception = assertThrows(AuthException.class,
                () -> authService.login(new LoginRequest(EMAIL, PASSWORD)));

        assertEquals(AuthException.Kind.INVALID_CREDENTIALS, exception.getKind());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
        assertNull(user.getLockedUntil());
        verify(loginAttemptRepository).save(any(LoginAttemptEntity.class));
    }

    @Test
    void loginLocksAccountOnceFailureThresholdIsReached() {
        UUID userId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(credentialRepository.findByUserId(userId))
                .thenReturn(Optional.of(CredentialEntity.of(userId, PASSWORD_HASH)));
        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH)).thenReturn(false);
        when(loginAttemptRepository.countRecentFailures(eq(EMAIL), any(Instant.class))).thenReturn(5L);

        AuthException exception = assertThrows(AuthException.class,
                () -> authService.login(new LoginRequest(EMAIL, PASSWORD)));

        assertEquals(AuthException.Kind.INVALID_CREDENTIALS, exception.getKind());
        assertEquals(UserStatus.LOCKED, user.getStatus());
        assertNotNull(user.getLockedUntil());
        assertTrue(user.getLockedUntil().isAfter(Instant.now()));
    }

    @Test
    void loginFailsClosedWhenUserRoleServiceIsUnavailable() {
        UUID userId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(credentialRepository.findByUserId(userId))
                .thenReturn(Optional.of(CredentialEntity.of(userId, PASSWORD_HASH)));
        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH)).thenReturn(true);
        when(userRoleClient.fetchRoles(userId)).thenThrow(new UserRoleClientException("down", null));

        AuthException exception = assertThrows(AuthException.class,
                () -> authService.login(new LoginRequest(EMAIL, PASSWORD)));

        assertEquals(AuthException.Kind.SERVICE_UNAVAILABLE, exception.getKind());
        verify(refreshTokenRepository, never()).save(any(RefreshTokenEntity.class));
    }

    @Test
    void loginRefusesToIssueTokenWithoutRoles() {
        UUID userId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(credentialRepository.findByUserId(userId))
                .thenReturn(Optional.of(CredentialEntity.of(userId, PASSWORD_HASH)));
        when(passwordEncoder.matches(PASSWORD, PASSWORD_HASH)).thenReturn(true);
        when(userRoleClient.fetchRoles(userId)).thenReturn(new UserRoleSnapshot(Set.of(), Set.of()));

        AuthException exception = assertThrows(AuthException.class,
                () -> authService.login(new LoginRequest(EMAIL, PASSWORD)));

        assertEquals(AuthException.Kind.SERVICE_UNAVAILABLE, exception.getKind());
        verify(refreshTokenRepository, never()).save(any(RefreshTokenEntity.class));
    }

    @Test
    void refreshRotatesTokenAndRevokesThePresentedOne() {
        UUID userId = UUID.randomUUID();
        UserEntity user = activeUser(userId);
        RefreshTokenEntity stored = RefreshTokenEntity.issued(
                userId, TokenService.sha256Hex("rt-1"), Instant.now().plus(Duration.ofDays(7)), null);
        when(refreshTokenRepository.findByTokenHash(stored.getTokenHash())).thenReturn(Optional.of(stored));
        when(refreshTokenStore.isActive(stored.getTokenHash())).thenReturn(true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        stubRoles(userId);

        AuthResponse response = authService.refresh(new RefreshRequest("rt-1"));

        assertNotNull(stored.getRevokedAt());
        verify(refreshTokenStore).revoke(stored.getTokenHash());
        assertNotEquals("rt-1", response.refreshToken());

        ArgumentCaptor<RefreshTokenEntity> tokenCaptor = ArgumentCaptor.forClass(RefreshTokenEntity.class);
        verify(refreshTokenRepository).save(tokenCaptor.capture());
        assertEquals(stored.getId(), tokenCaptor.getValue().getRotatedFrom());
        assertEquals(userId, tokenCaptor.getValue().getUserId());
    }

    @Test
    void refreshWithUnknownTokenIsRejected() {
        when(refreshTokenRepository.findByTokenHash(anyString())).thenReturn(Optional.empty());

        AuthException exception = assertThrows(AuthException.class,
                () -> authService.refresh(new RefreshRequest("nope")));

        assertEquals(AuthException.Kind.INVALID_REFRESH_TOKEN, exception.getKind());
    }

    @Test
    void refreshReuseRevokesTheWholeTokenFamily() {
        UUID userId = UUID.randomUUID();
        Instant expiresAt = Instant.now().plus(Duration.ofDays(7));
        RefreshTokenEntity root = RefreshTokenEntity.issued(userId, TokenService.sha256Hex("r1"), expiresAt, null);
        RefreshTokenEntity child = RefreshTokenEntity.issued(userId, TokenService.sha256Hex("r2"), expiresAt,
                root.getId());
        child.revoke();
        RefreshTokenEntity grandchild = RefreshTokenEntity.issued(userId, TokenService.sha256Hex("r3"), expiresAt,
                child.getId());

        when(refreshTokenRepository.findByTokenHash(child.getTokenHash())).thenReturn(Optional.of(child));
        when(refreshTokenRepository.findById(root.getId())).thenReturn(Optional.of(root));
        when(refreshTokenRepository.findById(child.getId())).thenReturn(Optional.of(child));
        when(refreshTokenRepository.findById(grandchild.getId())).thenReturn(Optional.of(grandchild));
        when(refreshTokenRepository.findByRotatedFrom(root.getId())).thenReturn(List.of(child));
        when(refreshTokenRepository.findByRotatedFrom(child.getId())).thenReturn(List.of(grandchild));
        when(refreshTokenRepository.findByRotatedFrom(grandchild.getId())).thenReturn(List.of());

        AuthException exception = assertThrows(AuthException.class,
                () -> authService.refresh(new RefreshRequest("r2")));

        assertEquals(AuthException.Kind.INVALID_REFRESH_TOKEN, exception.getKind());
        assertNotNull(root.getRevokedAt());
        assertNotNull(child.getRevokedAt());
        assertNotNull(grandchild.getRevokedAt());
        verify(refreshTokenStore).revoke(root.getTokenHash());
        verify(refreshTokenStore).revoke(child.getTokenHash());
        verify(refreshTokenStore).revoke(grandchild.getTokenHash());
    }

    @Test
    void refreshWithRevokedRedisEntryIsRejected() {
        UUID userId = UUID.randomUUID();
        RefreshTokenEntity stored = RefreshTokenEntity.issued(
                userId, TokenService.sha256Hex("rt-1"), Instant.now().plus(Duration.ofDays(7)), null);
        when(refreshTokenRepository.findByTokenHash(stored.getTokenHash())).thenReturn(Optional.of(stored));
        when(refreshTokenStore.isActive(stored.getTokenHash())).thenReturn(false);

        AuthException exception = assertThrows(AuthException.class,
                () -> authService.refresh(new RefreshRequest("rt-1")));

        assertEquals(AuthException.Kind.INVALID_REFRESH_TOKEN, exception.getKind());
        assertNull(stored.getRevokedAt());
    }

    @Test
    void refreshWithExpiredTokenIsRejected() {
        UUID userId = UUID.randomUUID();
        RefreshTokenEntity stored = RefreshTokenEntity.issued(
                userId, TokenService.sha256Hex("rt-1"), Instant.now().minusSeconds(1), null);
        when(refreshTokenRepository.findByTokenHash(stored.getTokenHash())).thenReturn(Optional.of(stored));

        AuthException exception = assertThrows(AuthException.class,
                () -> authService.refresh(new RefreshRequest("rt-1")));

        assertEquals(AuthException.Kind.INVALID_REFRESH_TOKEN, exception.getKind());
    }

    @Test
    void refreshForUnverifiedUserIsRejected() {
        UUID userId = UUID.randomUUID();
        UserEntity user = UserEntity.pendingVerification(userId, EMAIL, "User");
        RefreshTokenEntity stored = RefreshTokenEntity.issued(
                userId, TokenService.sha256Hex("rt-1"), Instant.now().plus(Duration.ofDays(7)), null);
        when(refreshTokenRepository.findByTokenHash(stored.getTokenHash())).thenReturn(Optional.of(stored));
        when(refreshTokenStore.isActive(stored.getTokenHash())).thenReturn(true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        AuthException exception = assertThrows(AuthException.class,
                () -> authService.refresh(new RefreshRequest("rt-1")));

        assertEquals(AuthException.Kind.INVALID_REFRESH_TOKEN, exception.getKind());
    }

    @Test
    void verifyEmailActivatesUserAndConsumesToken() {
        UUID userId = UUID.randomUUID();
        UserEntity user = UserEntity.pendingVerification(userId, EMAIL, "User");
        EmailVerificationEntity verification = EmailVerificationEntity.of(
                userId, TokenService.sha256Hex("vtoken"), Instant.now().plus(Duration.ofHours(24)));
        when(emailVerificationRepository.findByTokenHash(verification.getTokenHash()))
                .thenReturn(Optional.of(verification));
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        authService.verifyEmail("vtoken");

        assertEquals(UserStatus.ACTIVE, user.getStatus());
        assertNotNull(user.getEmailVerifiedAt());
        assertNotNull(verification.getConsumedAt());
    }

    @Test
    void verifyEmailRejectsConsumedToken() {
        UUID userId = UUID.randomUUID();
        UserEntity user = UserEntity.pendingVerification(userId, EMAIL, "User");
        EmailVerificationEntity verification = EmailVerificationEntity.of(
                userId, TokenService.sha256Hex("vtoken"), Instant.now().plus(Duration.ofHours(24)));
        verification.consume();
        when(emailVerificationRepository.findByTokenHash(verification.getTokenHash()))
                .thenReturn(Optional.of(verification));

        AuthException exception = assertThrows(AuthException.class, () -> authService.verifyEmail("vtoken"));

        assertEquals(AuthException.Kind.INVALID_VERIFICATION_TOKEN, exception.getKind());
        assertEquals(UserStatus.PENDING_VERIFICATION, user.getStatus());
    }

    @Test
    void verifyEmailRejectsExpiredToken() {
        UUID userId = UUID.randomUUID();
        EmailVerificationEntity verification = EmailVerificationEntity.of(
                userId, TokenService.sha256Hex("vtoken"), Instant.now().minusSeconds(1));
        when(emailVerificationRepository.findByTokenHash(verification.getTokenHash()))
                .thenReturn(Optional.of(verification));

        AuthException exception = assertThrows(AuthException.class, () -> authService.verifyEmail("vtoken"));

        assertEquals(AuthException.Kind.INVALID_VERIFICATION_TOKEN, exception.getKind());
    }

    @Test
    void verifyEmailRejectsUnknownToken() {
        when(emailVerificationRepository.findByTokenHash(anyString())).thenReturn(Optional.empty());

        AuthException exception = assertThrows(AuthException.class, () -> authService.verifyEmail("nope"));

        assertEquals(AuthException.Kind.INVALID_VERIFICATION_TOKEN, exception.getKind());
    }
}