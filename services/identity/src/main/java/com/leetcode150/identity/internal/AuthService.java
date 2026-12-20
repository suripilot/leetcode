package com.leetcode150.identity.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leetcode150.common.events.OutboxEventWriter;
import com.leetcode150.common.events.UserRegisteredEvent;
import com.leetcode150.common.web.CorrelationIds;
import com.leetcode150.identity.api.AuthResponse;
import com.leetcode150.identity.api.LoginRequest;
import com.leetcode150.identity.api.RefreshRequest;
import com.leetcode150.identity.api.RegisterRequest;
import com.leetcode150.identity.api.RegistrationResult;
import com.leetcode150.identity.internal.rbac.UserRoleClient;
import com.leetcode150.identity.internal.rbac.UserRoleClientException;
import com.leetcode150.identity.internal.rbac.UserRoleSnapshot;

@Service
@Transactional(noRollbackFor = AuthException.class)
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final Duration VERIFICATION_TTL = Duration.ofHours(24);

    private final UserRepository userRepository;
    private final CredentialRepository credentialRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final EmailVerificationRepository emailVerificationRepository;
    private final LoginAttemptRepository loginAttemptRepository;
    private final RedisRefreshTokenStore refreshTokenStore;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final EmailSender emailSender;
    private final UserRoleClient userRoleClient;
    private final LockoutProperties lockoutProperties;
    private final JwtProperties jwtProperties;
    private final OutboxEventWriter outboxEventWriter;

    AuthService(UserRepository userRepository,
                CredentialRepository credentialRepository,
                RefreshTokenRepository refreshTokenRepository,
                EmailVerificationRepository emailVerificationRepository,
                LoginAttemptRepository loginAttemptRepository,
                RedisRefreshTokenStore refreshTokenStore,
                PasswordEncoder passwordEncoder,
                TokenService tokenService,
                EmailSender emailSender,
                UserRoleClient userRoleClient,
                LockoutProperties lockoutProperties,
                JwtProperties jwtProperties,
                OutboxEventWriter outboxEventWriter) {
        this.userRepository = userRepository;
        this.credentialRepository = credentialRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.emailVerificationRepository = emailVerificationRepository;
        this.loginAttemptRepository = loginAttemptRepository;
        this.refreshTokenStore = refreshTokenStore;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.emailSender = emailSender;
        this.userRoleClient = userRoleClient;
        this.lockoutProperties = lockoutProperties;
        this.jwtProperties = jwtProperties;
        this.outboxEventWriter = outboxEventWriter;
    }

    public RegistrationResult register(RegisterRequest request) {
        String email = request.email().toLowerCase();
        if (userRepository.findByEmail(email).isPresent()) {
            throw AuthException.emailTaken();
        }
        UUID userId = UUID.randomUUID();
        try {
            userRoleClient.assignDefaultRole(userId);
        } catch (UserRoleClientException e) {
            throw AuthException.serviceUnavailable(e);
        }
        UserEntity user = UserEntity.pendingVerification(userId, email, request.displayName());
        userRepository.save(user);
        credentialRepository.save(CredentialEntity.of(user.getId(), passwordEncoder.encode(request.password())));

        String verificationToken = TokenService.newOpaqueToken();
        emailVerificationRepository.save(EmailVerificationEntity.of(
                user.getId(), TokenService.sha256Hex(verificationToken), Instant.now().plus(VERIFICATION_TTL)));
        emailSender.sendVerificationEmail(email, user.getDisplayName(), verificationToken);
        // Transactional outbox (brief P2.5): the event row commits with the
        // registration; the relay publishes it to Kafka afterwards.
        outboxEventWriter.write(UserRegisteredEvent.of(
                user.getId(), email, request.displayName(), currentCorrelationId()));
        // Request-scoped line (brief P2.5, D6): MDC carries correlationId +
        // traceId, so the registration is findable in Loki/Tempo by correlation.
        log.info("Registered user {}", user.getId());
        return new RegistrationResult(user.getId(), email);
    }

    /**
     * Correlation ID of the inbound request when the MVC filters have captured one
     * (see {@code CorrelationIdFilter}); a fresh ID keeps the event traceable when
     * registration runs outside a request thread.
     */
    private String currentCorrelationId() {
        String correlationId = MDC.get(CorrelationIds.MDC_KEY);
        return (correlationId == null || correlationId.isBlank()) ? UUID.randomUUID().toString() : correlationId;
    }

    public AuthResponse login(LoginRequest request) {
        String email = request.email().toLowerCase();
        Instant now = Instant.now();

        UserEntity user = userRepository.findByEmail(email).orElse(null);
        if (user == null) {
            recordAttempt(email, false);
            throw AuthException.invalidCredentials();
        }
        if (user.getStatus() == UserStatus.LOCKED) {
            if (user.isLockedAt(now)) {
                recordAttempt(email, false);
                throw AuthException.accountLocked();
            }
            user.unlock();
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            recordAttempt(email, false);
            throw AuthException.emailNotVerified();
        }

        CredentialEntity credential = credentialRepository.findByUserId(user.getId()).orElseThrow();
        if (!passwordEncoder.matches(request.password(), credential.getPasswordHash())) {
            recordAttempt(email, false);
            loginAttemptRepository.flush();
            long failures = loginAttemptRepository.countRecentFailures(email, now.minus(lockoutProperties.lockDuration()));
            if (failures >= lockoutProperties.maxFailedAttempts()) {
                user.lockUntil(now.plus(lockoutProperties.lockDuration()));
            }
            throw AuthException.invalidCredentials();
        }

        recordAttempt(email, true);
        return buildAuthResponse(user, null);
    }

    public AuthResponse refresh(RefreshRequest request) {
        String tokenHash = TokenService.sha256Hex(request.refreshToken());
        RefreshTokenEntity stored = refreshTokenRepository.findByTokenHash(tokenHash).orElse(null);
        if (stored == null) {
            throw AuthException.invalidRefreshToken();
        }
        if (stored.getRevokedAt() != null) {
            log.warn("Refresh token reuse detected; revoking the whole token family");
            revokeFamily(stored);
            throw AuthException.invalidRefreshToken();
        }
        if (!stored.isActiveAt(Instant.now()) || !refreshTokenStore.isActive(tokenHash)) {
            throw AuthException.invalidRefreshToken();
        }
        UserEntity user = userRepository.findById(stored.getUserId())
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(AuthException::invalidRefreshToken);

        stored.revoke();
        refreshTokenStore.revoke(tokenHash);
        return buildAuthResponse(user, stored.getId());
    }

    public void verifyEmail(String token) {
        String tokenHash = TokenService.sha256Hex(token);
        EmailVerificationEntity verification = emailVerificationRepository.findByTokenHash(tokenHash)
                .filter(v -> v.isUsableAt(Instant.now()))
                .orElseThrow(AuthException::invalidVerificationToken);
        UserEntity user = userRepository.findById(verification.getUserId())
                .orElseThrow(AuthException::invalidVerificationToken);
        user.markEmailVerified();
        verification.consume();
    }

    private AuthResponse buildAuthResponse(UserEntity user, UUID rotatedFrom) {
        UserRoleSnapshot snapshot;
        try {
            snapshot = userRoleClient.fetchRoles(user.getId());
        } catch (UserRoleClientException e) {
            throw AuthException.serviceUnavailable(e);
        }
        if (snapshot.roles().isEmpty()) {
            log.warn("Refusing to issue a token without roles for user {}", user.getId());
            throw AuthException.serviceUnavailable(null);
        }
        String accessToken = tokenService.issueAccessToken(user, snapshot);
        String refreshToken = TokenService.newOpaqueToken();
        String tokenHash = TokenService.sha256Hex(refreshToken);
        Instant expiresAt = Instant.now().plus(jwtProperties.refreshTokenTtl());
        refreshTokenRepository.save(RefreshTokenEntity.issued(user.getId(), tokenHash, expiresAt, rotatedFrom));
        refreshTokenStore.store(tokenHash, user.getId(), jwtProperties.refreshTokenTtl());
        return new AuthResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                accessToken,
                refreshToken,
                "Bearer",
                jwtProperties.accessTokenTtl().toSeconds(),
                snapshot.roles());
    }

    private void revokeFamily(RefreshTokenEntity presented) {
        UUID rootId = presented.getId();
        Optional<RefreshTokenEntity> current = refreshTokenRepository.findById(rootId);
        while (current.isPresent() && current.get().getRotatedFrom() != null) {
            rootId = current.get().getRotatedFrom();
            current = refreshTokenRepository.findById(rootId);
        }
        Deque<UUID> pending = new ArrayDeque<>();
        pending.add(rootId);
        while (!pending.isEmpty()) {
            UUID id = pending.poll();
            refreshTokenRepository.findById(id).ifPresent(token -> {
                if (token.getRevokedAt() == null) {
                    token.revoke();
                }
                refreshTokenStore.revoke(token.getTokenHash());
                refreshTokenRepository.findByRotatedFrom(id)
                        .forEach(child -> pending.add(child.getId()));
            });
        }
    }

    private void recordAttempt(String email, boolean success) {
        loginAttemptRepository.save(LoginAttemptEntity.of(email, success));
    }
}