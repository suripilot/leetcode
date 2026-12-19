package com.leetcode150.platform.rbac.api;

import java.util.Set;
import java.util.UUID;

public interface UserRoleFacade {

    void grantDefaultRole(UUID userId);

    Set<String> roleNames(UUID userId);

    Set<String> permissionNames(UUID userId);
}