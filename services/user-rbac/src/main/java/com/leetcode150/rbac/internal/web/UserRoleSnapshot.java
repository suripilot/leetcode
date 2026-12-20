package com.leetcode150.rbac.internal.web;

import java.util.Set;

public record UserRoleSnapshot(Set<String> roles, Set<String> permissions) {

    public UserRoleSnapshot {
        roles = roles == null ? Set.of() : roles;
        permissions = permissions == null ? Set.of() : permissions;
    }
}