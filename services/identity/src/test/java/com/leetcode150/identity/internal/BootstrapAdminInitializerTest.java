package com.leetcode150.identity.internal;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import com.leetcode150.common.security.Roles;
import com.leetcode150.identity.internal.rbac.UserRoleClient;
import com.leetcode150.identity.internal.rbac.UserRoleClientException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BootstrapAdminInitializerTest {

    private UserRepository userRepository;
    private CredentialRepository credentialRepository;
    private PasswordEncoder passwordEncoder;
    private UserRoleClient userRoleClient;
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        credentialRepository = mock(CredentialRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        userRoleClient = mock(UserRoleClient.class);
        transactionTemplate = mock(TransactionTemplate.class);
        doAnswer(invocation -> {
            Consumer<TransactionStatus> action = invocation.getArgument(0);
            action.accept(mock(TransactionStatus.class));
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
    }

    private BootstrapAdminInitializer initializer(BootstrapAdminProperties properties) {
        return new BootstrapAdminInitializer(properties, userRepository, credentialRepository,
                passwordEncoder, userRoleClient, transactionTemplate);
    }

    @Test
    void skipsWhenNotConfigured() {
        initializer(new BootstrapAdminProperties(null, null)).initialize();
        initializer(new BootstrapAdminProperties("  ", "pw")).initialize();

        verifyNoInteractions(userRepository, credentialRepository, userRoleClient, passwordEncoder);
    }

    @Test
    void seedsNewAdminWithSuperAdminRole() {
        when(userRepository.findByEmail("admin@test.dev")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("secret123")).thenReturn("$argon2id$hash");

        initializer(new BootstrapAdminProperties("Admin@Test.dev", "secret123")).initialize();

        ArgumentCaptor<UUID> userIdCaptor = ArgumentCaptor.forClass(UUID.class);
        verify(userRoleClient).assignRole(userIdCaptor.capture(), eq(Roles.SUPER_ADMIN));

        ArgumentCaptor<UserEntity> userCaptor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userRepository).save(userCaptor.capture());
        UserEntity savedUser = userCaptor.getValue();
        assertEquals(userIdCaptor.getValue(), savedUser.getId());
        assertEquals("admin@test.dev", savedUser.getEmail());
        assertEquals(UserStatus.ACTIVE, savedUser.getStatus());
        assertNotNull(savedUser.getEmailVerifiedAt());

        ArgumentCaptor<CredentialEntity> credentialCaptor = ArgumentCaptor.forClass(CredentialEntity.class);
        verify(credentialRepository).save(credentialCaptor.capture());
        assertEquals(userIdCaptor.getValue(), credentialCaptor.getValue().getUserId());
    }

    @Test
    void verifiesExistingUnverifiedAdmin() {
        UUID userId = UUID.randomUUID();
        UserEntity existing = UserEntity.pendingVerification(userId, "admin@test.dev", "Platform Admin");
        when(userRepository.findByEmail("admin@test.dev")).thenReturn(Optional.of(existing));

        initializer(new BootstrapAdminProperties("admin@test.dev", "secret123")).initialize();

        verify(userRoleClient).assignRole(userId, Roles.SUPER_ADMIN);
        verify(userRepository).save(existing);
        assertEquals(UserStatus.ACTIVE, existing.getStatus());
        verify(credentialRepository, never()).save(any(CredentialEntity.class));
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    void skipsSaveForAlreadyActiveAdmin() {
        UUID userId = UUID.randomUUID();
        UserEntity existing = UserEntity.pendingVerification(userId, "admin@test.dev", "Platform Admin");
        existing.markEmailVerified();
        when(userRepository.findByEmail("admin@test.dev")).thenReturn(Optional.of(existing));

        initializer(new BootstrapAdminProperties("admin@test.dev", "secret123")).initialize();

        verify(userRoleClient).assignRole(userId, Roles.SUPER_ADMIN);
        verify(userRepository, never()).save(any(UserEntity.class));
    }

    @Test
    void retriesWhenUserRoleServiceIsUnavailable() {
        UUID userId = UUID.randomUUID();
        UserEntity existing = UserEntity.pendingVerification(userId, "admin@test.dev", "Platform Admin");
        existing.markEmailVerified();
        when(userRepository.findByEmail("admin@test.dev")).thenReturn(Optional.of(existing));
        doThrow(new UserRoleClientException("down", null)).doNothing()
                .when(userRoleClient).assignRole(any(UUID.class), anyString());

        initializer(new BootstrapAdminProperties("admin@test.dev", "secret123")).initialize();

        verify(userRoleClient, times(2)).assignRole(userId, Roles.SUPER_ADMIN);
    }
}