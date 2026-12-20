package com.leetcode150.rbac.internal;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.leetcode150.rbac.internal.web.UserRoleSnapshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RoleAssignmentServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID FREE_ROLE_ID = UUID.fromString("00000000-0000-0000-0000-000000000006");
    private static final UUID ADMIN_ROLE_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private RoleRepository roleRepository;
    private UserRoleRepository userRoleRepository;
    private AuditEventRepository auditEventRepository;
    private RoleAssignmentService service;

    @BeforeEach
    void setUp() {
        roleRepository = mock(RoleRepository.class);
        userRoleRepository = mock(UserRoleRepository.class);
        auditEventRepository = mock(AuditEventRepository.class);
        service = new RoleAssignmentService(roleRepository, userRoleRepository, auditEventRepository, "FREE_USER");
    }

    private RoleEntity role(UUID id, String name) {
        return new RoleEntity(id, name, name + " role");
    }

    @Test
    void assignUsesDefaultRoleWhenNoneGiven() {
        when(roleRepository.findByName("FREE_USER")).thenReturn(Optional.of(role(FREE_ROLE_ID, "FREE_USER")));
        when(userRoleRepository.existsByUserIdAndRoleId(USER_ID, FREE_ROLE_ID)).thenReturn(false);
        when(roleRepository.findRoleNamesByUserId(USER_ID)).thenReturn(List.of("FREE_USER"));
        when(userRoleRepository.findPermissionNamesByUserId(USER_ID))
                .thenReturn(List.of("PROBLEM_VIEW", "SOLUTION_SUBMIT"));

        UserRoleSnapshot snapshot = service.assign(USER_ID, null, null, "internal");

        assertEquals(Set.of("FREE_USER"), snapshot.roles());
        assertEquals(Set.of("PROBLEM_VIEW", "SOLUTION_SUBMIT"), snapshot.permissions());

        ArgumentCaptor<UserRoleEntity> assignmentCaptor = ArgumentCaptor.forClass(UserRoleEntity.class);
        verify(userRoleRepository).save(assignmentCaptor.capture());
        assertEquals(USER_ID, assignmentCaptor.getValue().getUserId());
        assertEquals(FREE_ROLE_ID, assignmentCaptor.getValue().getRoleId());

        ArgumentCaptor<AuditEventEntity> auditCaptor = ArgumentCaptor.forClass(AuditEventEntity.class);
        verify(auditEventRepository).save(auditCaptor.capture());
        assertEquals(USER_ID.toString(), auditCaptor.getValue().getTarget());
        assertNull(auditCaptor.getValue().getActorId());
    }

    @Test
    void assignSkipsDuplicateAndStillAudits() {
        when(roleRepository.findByName("ADMIN")).thenReturn(Optional.of(role(ADMIN_ROLE_ID, "ADMIN")));
        when(userRoleRepository.existsByUserIdAndRoleId(USER_ID, ADMIN_ROLE_ID)).thenReturn(true);
        when(roleRepository.findRoleNamesByUserId(USER_ID)).thenReturn(List.of("ADMIN"));
        when(userRoleRepository.findPermissionNamesByUserId(USER_ID)).thenReturn(List.of("PROBLEM_EDIT"));

        service.assign(USER_ID, "ADMIN", USER_ID, "admin");

        verify(userRoleRepository, never()).save(any(UserRoleEntity.class));
        ArgumentCaptor<AuditEventEntity> auditCaptor = ArgumentCaptor.forClass(AuditEventEntity.class);
        verify(auditEventRepository).save(auditCaptor.capture());
        assertEquals(USER_ID, auditCaptor.getValue().getActorId());
    }

    @Test
    void assignUnknownRoleThrows() {
        when(roleRepository.findByName("NOPE")).thenReturn(Optional.empty());

        assertThrows(UnknownRoleException.class, () -> service.assign(USER_ID, "NOPE", null, "internal"));

        verify(userRoleRepository, never()).save(any(UserRoleEntity.class));
    }

    @Test
    void revokeDeletesAssignmentAndAudits() {
        when(roleRepository.findByName("ADMIN")).thenReturn(Optional.of(role(ADMIN_ROLE_ID, "ADMIN")));
        when(userRoleRepository.findById(new UserRoleEntity.Pk(USER_ID, ADMIN_ROLE_ID)))
                .thenReturn(Optional.of(new UserRoleEntity(USER_ID, ADMIN_ROLE_ID)));

        service.revoke(USER_ID, "ADMIN", USER_ID);

        verify(userRoleRepository).delete(any(UserRoleEntity.class));
        ArgumentCaptor<AuditEventEntity> auditCaptor = ArgumentCaptor.forClass(AuditEventEntity.class);
        verify(auditEventRepository).save(auditCaptor.capture());
        assertEquals(USER_ID.toString(), auditCaptor.getValue().getTarget());
        assertEquals(USER_ID, auditCaptor.getValue().getActorId());
    }

    @Test
    void revokeUnknownAssignmentThrows() {
        when(roleRepository.findByName("ADMIN")).thenReturn(Optional.of(role(ADMIN_ROLE_ID, "ADMIN")));
        when(userRoleRepository.findById(any(UserRoleEntity.Pk.class))).thenReturn(Optional.empty());

        assertThrows(RoleAssignmentNotFoundException.class, () -> service.revoke(USER_ID, "ADMIN", USER_ID));

        verify(userRoleRepository, never()).delete(any(UserRoleEntity.class));
    }

    @Test
    void revokeUnknownRoleThrows() {
        when(roleRepository.findByName("NOPE")).thenReturn(Optional.empty());

        assertThrows(UnknownRoleException.class, () -> service.revoke(USER_ID, "NOPE", USER_ID));
    }
}