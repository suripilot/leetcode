package com.leetcode150.rbac.internal;

import java.util.UUID;

public class RoleAssignmentNotFoundException extends RuntimeException {

    public RoleAssignmentNotFoundException(UUID userId, String roleName) {
        super("Role " + roleName + " is not assigned to user " + userId);
    }
}