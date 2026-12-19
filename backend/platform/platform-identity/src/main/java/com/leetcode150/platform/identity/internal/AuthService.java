package com.leetcode150.platform.identity.internal;

import com.leetcode150.platform.identity.api.AuthResponse;
import com.leetcode150.platform.identity.api.LoginRequest;
import com.leetcode150.platform.identity.api.RefreshRequest;
import com.leetcode150.platform.identity.api.RegisterRequest;
import com.leetcode150.platform.identity.api.RegistrationResult;
import com.leetcode150.platform.identity.api.UserRegistered;
import com.leetcode150.platform.rbac.api.UserRoleFacade;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class AuthService {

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
    private final UserRoleFacade userRoleFacade;
    private final ApplicationEventPublisher eventPublisher;
    private final LockoutProperties lockoutProperties;
    private final JwtProperties jwtProperties;

    AuthService(UserRepository userRepository,
                CredentialRepository credentialRepository,
                RefreshTokenRepository refreshTokenRepository,
                EmailVerificationRepository emailVerificationRepository,
                LoginAttemptRepository loginAttemptRepository,
                RedisRefreshTokenStore refreshTokenStore,
                PasswordEncoder passwordEncoder,
                TokenService tokenService,
                EmailSender emailSender,
                UserRoleFacade userRoleFacade,
                ApplicationEventPublisher eventPublisher,
                LockoutProperties lockoutProperties,
                JwtProperties jwtProperties) {
        this.userRepository = userRepository;
        this.credentialRepository = credentialRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.emailVerificationRepository = emailVerificationRepository;
        this.loginAttemptRepository = loginAttemptRepository;
        this.refreshTokenStore = refreshTokenStore;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.emailSender = emailSender;
        this.userRoleFacade = userRoleFacade;
        this.eventPublisher = eventPublisher;
        this.lockoutProperties = lockoutProperties;
        this.jwtProperties = jwtProperties;
    }

    public RegistrationResult register(RegisterRequest request) {
        String email = request.email().toLowerCase();
        if (userRepository.findByEmail(email).isPresent()) {
            throw AuthException.emailTaken();
        }
        UserEntity user = UserEntity.pendingVerification(email, request.displayName());
        userRepository.save(user);
        credentialRepository.save(CredentialEntity.of(user.getId(), passwordEncoder.encode(request.password())));
        userRoleFacade.grantDefaultRole(user.getId());

        String verificationToken = TokenService.newOpaqueToken();
        emailVerificationRepository.save(EmailVerificationEntity.of(
                user.getId(), TokenService.sha256Hex(verificationToken), Instant.now().plus(VERIFICATION_TTL)));
        emailSender.sendVerificationEmail(email, user.getDisplayName(), verificationToken);

        eventPublisher.publishEvent(new UserRegistered(user.getId(), email, user.getDisplayName()));
        return new RegistrationResult(user.getId(), email);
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
        if (stored == null || !stored.isActiveAt(Instant.now()) || !refreshTokenStore.isActive(tokenHash)) {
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
        String accessToken = tokenService.issueAccessToken(user);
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
                userRoleFacade.roleNames(user.getId()));
    }

    private void recordAttempt(String email, boolean success) {
        loginAttemptRepository.save(LoginAttemptEntity.of(email, success));
    }
}