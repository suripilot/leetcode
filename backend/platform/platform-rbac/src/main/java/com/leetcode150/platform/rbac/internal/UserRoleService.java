package com.leetcode150.platform.rbac.internal;

import com.leetcode150.platform.rbac.api.UserRoleFacade;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class UserRoleService implements UserRoleFacade {

    static final String DEFAULT_ROLE = "FREE_USER";

    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;

    UserRoleService(RoleRepository roleRepository, UserRoleRepository userRoleRepository) {
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
    }

    @Override
    public void grantDefaultRole(UUID userId) {
        RoleEntity role = roleRepository.findByName(DEFAULT_ROLE)
                .orElseThrow(() -> new IllegalStateException("Default role " + DEFAULT_ROLE + " is not seeded"));
        if (!userRoleRepository.existsByUserIdAndRoleId(userId, role.getId())) {
            userRoleRepository.save(new UserRoleEntity(userId, role.getId()));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> roleNames(UUID userId) {
        return new HashSet<>(roleRepository.findRoleNamesByUserId(userId));
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> permissionNames(UUID userId) {
        return new HashSet<>(userRoleRepository.findPermissionNamesByUserId(userId));
    }
}