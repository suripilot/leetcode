package com.leetcode150.rbac.internal;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leetcode150.rbac.internal.web.UserRoleSnapshot;

@Service
@Transactional
public class RoleAssignmentService {

    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final AuditEventRepository auditEventRepository;
    private final String defaultRole;

    RoleAssignmentService(RoleRepository roleRepository,
                          UserRoleRepository userRoleRepository,
                          AuditEventRepository auditEventRepository,
                          @Value("${leetcode150.rbac.default-role:FREE_USER}") String defaultRole) {
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.auditEventRepository = auditEventRepository;
        this.defaultRole = defaultRole;
    }

    public UserRoleSnapshot assign(UUID userId, String roleName, UUID actorId, String source) {
        String resolvedRole = (roleName == null || roleName.isBlank()) ? defaultRole : roleName;
        RoleEntity role = roleRepository.findByName(resolvedRole)
                .orElseThrow(() -> new UnknownRoleException(resolvedRole));
        if (!userRoleRepository.existsByUserIdAndRoleId(userId, role.getId())) {
            userRoleRepository.save(new UserRoleEntity(userId, role.getId()));
        }
        auditEventRepository.save(AuditEventEntity.of(actorId, "ROLE_ASSIGNED", userId.toString(),
                Map.of("role", role.getName(), "source", source)));
        return snapshot(userId);
    }

    public void revoke(UUID userId, String roleName, UUID actorId) {
        RoleEntity role = roleRepository.findByName(roleName)
                .orElseThrow(() -> new UnknownRoleException(roleName));
        UserRoleEntity assignment = userRoleRepository
                .findById(new UserRoleEntity.Pk(userId, role.getId()))
                .orElseThrow(() -> new RoleAssignmentNotFoundException(userId, roleName));
        userRoleRepository.delete(assignment);
        auditEventRepository.save(AuditEventEntity.of(actorId, "ROLE_REVOKED", userId.toString(),
                Map.of("role", roleName, "source", "admin")));
    }

    @Transactional(readOnly = true)
    public UserRoleSnapshot snapshot(UUID userId) {
        return new UserRoleSnapshot(
                new HashSet<>(roleRepository.findRoleNamesByUserId(userId)),
                new HashSet<>(userRoleRepository.findPermissionNamesByUserId(userId)));
    }
}