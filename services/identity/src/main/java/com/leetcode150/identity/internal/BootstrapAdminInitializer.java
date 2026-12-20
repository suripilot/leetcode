package com.leetcode150.identity.internal;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.leetcode150.common.security.Roles;
import com.leetcode150.identity.internal.rbac.UserRoleClient;
import com.leetcode150.identity.internal.rbac.UserRoleClientException;

@Component
public class BootstrapAdminInitializer {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdminInitializer.class);
    private static final int MAX_ATTEMPTS = 15;
    private static final Duration RETRY_DELAY = Duration.ofSeconds(2);

    private final BootstrapAdminProperties properties;
    private final UserRepository userRepository;
    private final CredentialRepository credentialRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserRoleClient userRoleClient;
    private final TransactionTemplate transactionTemplate;

    BootstrapAdminInitializer(BootstrapAdminProperties properties,
                              UserRepository userRepository,
                              CredentialRepository credentialRepository,
                              PasswordEncoder passwordEncoder,
                              UserRoleClient userRoleClient,
                              TransactionTemplate transactionTemplate) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.credentialRepository = credentialRepository;
        this.passwordEncoder = passwordEncoder;
        this.userRoleClient = userRoleClient;
        this.transactionTemplate = transactionTemplate;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        initialize();
    }

    void initialize() {
        if (!properties.configured()) {
            log.debug("Bootstrap admin not configured (no credentials in Vault); skipping");
            return;
        }
        String email = properties.email().toLowerCase();
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                seedAdmin(email);
                return;
            } catch (UserRoleClientException e) {
                if (attempt == MAX_ATTEMPTS) {
                    log.error("Bootstrap admin seeding gave up after {} attempts: user-rbac unreachable", attempt, e);
                    return;
                }
                log.warn("Bootstrap admin seeding attempt {}/{} failed: user-rbac unreachable; retrying",
                        attempt, MAX_ATTEMPTS);
                sleep();
            }
        }
    }

    private void seedAdmin(String email) {
        Optional<UserEntity> existing = userRepository.findByEmail(email);
        if (existing.isPresent()) {
            UserEntity user = existing.get();
            userRoleClient.assignRole(user.getId(), Roles.SUPER_ADMIN);
            if (user.getEmailVerifiedAt() == null) {
                user.markEmailVerified();
                transactionTemplate.executeWithoutResult(status -> userRepository.save(user));
            }
            log.info("Bootstrap admin account verified and SUPER_ADMIN role ensured (id={})", user.getId());
            return;
        }
        UUID userId = UUID.randomUUID();
        userRoleClient.assignRole(userId, Roles.SUPER_ADMIN);
        String passwordHash = passwordEncoder.encode(properties.password());
        UserEntity user = UserEntity.bootstrap(userId, email, "Platform Admin");
        transactionTemplate.executeWithoutResult(status -> {
            userRepository.save(user);
            credentialRepository.save(CredentialEntity.of(userId, passwordHash, "bootstrap-admin"));
        });
        log.warn("Bootstrap SUPER_ADMIN account seeded (id={}) — dev-only; rotate credentials and "
                + "stop seeding in production", userId);
    }

    private static void sleep() {
        try {
            Thread.sleep(RETRY_DELAY.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}