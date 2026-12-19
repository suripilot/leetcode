package com.leetcode150.platform.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.leetcode150.platform.identity.api.LoginRequest;
import com.leetcode150.platform.identity.api.RegisterRequest;
import com.leetcode150.platform.identity.api.RegistrationResult;
import com.leetcode150.platform.identity.api.UserRegistered;
import com.leetcode150.platform.rbac.api.UserRoleFacade;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceTest {

    private UserRepository userRepository;
    private CredentialRepository credentialRepository;
    private RefreshTokenRepository refreshTokenRepository;
    private EmailVerificationRepository emailVerificationRepository;
    private LoginAttemptRepository loginAttemptRepository;
    private RedisRefreshTokenStore refreshTokenStore;
    private PasswordEncoder passwordEncoder;
    private EmailSender emailSender;
    private UserRoleFacade userRoleFacade;
    private ApplicationEventPublisher eventPublisher;
    private AuthService authService;

    private static final String EMAIL = "learner@example.com";
    private static final String PASSWORD = "correct-horse-battery";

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
        userRoleFacade = mock(UserRoleFacade.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        JwtProperties jwtProperties = new JwtProperties(
                "test-secret-value-that-is-long-enough-32b", "test-issuer",
                Duration.ofMinutes(15), Duration.ofDays(30));
        LockoutProperties lockout = new LockoutProperties(5, Duration.ofMinutes(15));
        authService = new AuthService(userRepository, credentialRepository, refreshTokenRepository,
                emailVerificationRepository, loginAttemptRepository, refreshTokenStore, passwordEncoder,
                new TokenService(jwtProperties, userRoleFacade), emailSender, userRoleFacade,
                eventPublisher, lockout, jwtProperties);
    }

    @Test
    void registerCreatesUserCredentialVerificationAndEvent() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
        when(passwordEncoder.encode(PASSWORD)).thenReturn("{bcrypt}hash");

        RegistrationResult result = authService.register(
                new RegisterRequest(EMAIL, "Learner", PASSWORD));

        assertThat(result.email()).isEqualTo(EMAIL);
        verify(userRepository).save(any(UserEntity.class));
        verify(credentialRepository).save(any(CredentialEntity.class));
        verify(userRoleFacade).grantDefaultRole(result.userId());
        verify(emailVerificationRepository).save(any(EmailVerificationEntity.class));
        verify(emailSender).sendVerificationEmail(eq(EMAIL), eq("Learner"), anyString());

        ArgumentCaptor<UserRegistered> event = ArgumentCaptor.forClass(UserRegistered.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().email()).isEqualTo(EMAIL);
    }

    @Test
    void registerRejectsDuplicateEmail() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(mock(UserEntity.class)));

        assertThatThrownBy(() -> authService.register(new RegisterRequest(EMAIL, "Learner", PASSWORD)))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("already registered");
        verify(userRepository, never()).save(any(UserEntity.class));
    }

    @Test
    void loginSucceedsForActiveUser() {
        UserEntity user = activeUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        CredentialEntity credential = mock(CredentialEntity.class);
        lenient().when(credential.getPasswordHash()).thenReturn("{bcrypt}hash");
        when(credentialRepository.findByUserId(user.getId())).thenReturn(Optional.of(credential));
        when(passwordEncoder.matches(PASSWORD, "{bcrypt}hash")).thenReturn(true);
        lenient().when(userRoleFacade.roleNames(user.getId())).thenReturn(Set.of("FREE_USER"));
        lenient().when(userRoleFacade.permissionNames(user.getId())).thenReturn(Set.of("PROBLEM_VIEW"));

        var response = authService.login(new LoginRequest(EMAIL, PASSWORD));

        assertThat(response.accessToken()).isNotBlank();
        assertThat(response.refreshToken()).isNotBlank();
        assertThat(response.roles()).containsExactly("FREE_USER");
        assertThat(response.expiresInSeconds()).isEqualTo(900);
        verify(refreshTokenRepository).save(any(RefreshTokenEntity.class));
        verify(refreshTokenStore).store(anyString(), eq(user.getId()), any(Duration.class));
        verify(loginAttemptRepository).save(any(LoginAttemptEntity.class));
    }

    @Test
    void loginFailsForWrongPassword() {
        UserEntity user = activeUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        CredentialEntity credential = mock(CredentialEntity.class);
        when(credential.getPasswordHash()).thenReturn("{bcrypt}hash");
        when(credentialRepository.findByUserId(user.getId())).thenReturn(Optional.of(credential));
        when(passwordEncoder.matches(PASSWORD, "{bcrypt}hash")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest(EMAIL, PASSWORD)))
                .isInstanceOf(AuthException.class);
    }

    @Test
    void loginLocksAccountAfterMaxFailures() {
        UserEntity user = activeUser();
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        CredentialEntity credential = mock(CredentialEntity.class);
        when(credential.getPasswordHash()).thenReturn("{bcrypt}hash");
        when(credentialRepository.findByUserId(user.getId())).thenReturn(Optional.of(credential));
        when(passwordEncoder.matches(PASSWORD, "{bcrypt}hash")).thenReturn(false);
        when(loginAttemptRepository.countRecentFailures(eq(EMAIL), any(Instant.class))).thenReturn(5L);

        assertThatThrownBy(() -> authService.login(new LoginRequest(EMAIL, PASSWORD)))
                .isInstanceOf(AuthException.class);

        assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
        assertThat(user.getLockedUntil()).isAfter(Instant.now());
    }

    @Test
    void loginRejectsUnverifiedUser() {
        UserEntity user = UserEntity.pendingVerification(EMAIL, "Learner");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(new LoginRequest(EMAIL, PASSWORD)))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("not verified");
    }

    @Test
    void verifyEmailActivatesUser() {
        String token = TokenService.newOpaqueToken();
        String hash = TokenService.sha256Hex(token);
        UserEntity user = UserEntity.pendingVerification(EMAIL, "Learner");
        EmailVerificationEntity verification = EmailVerificationEntity.of(user.getId(), hash, Instant.now().plus(Duration.ofHours(1)));
        when(emailVerificationRepository.findByTokenHash(hash)).thenReturn(Optional.of(verification));
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

        authService.verifyEmail(token);

        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getEmailVerifiedAt()).isNotNull();
        assertThat(verification.getConsumedAt()).isNotNull();
    }

    @Test
    void verifyEmailRejectsUnknownToken() {
        when(emailVerificationRepository.findByTokenHash(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.verifyEmail("nope"))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("invalid or expired");
    }

    private UserEntity activeUser() {
        UserEntity user = UserEntity.pendingVerification(EMAIL, "Learner");
        user.markEmailVerified();
        return user;
    }
}