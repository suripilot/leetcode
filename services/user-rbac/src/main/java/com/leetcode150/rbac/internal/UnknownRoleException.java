package com.leetcode150.rbac.internal;

public class UnknownRoleException extends RuntimeException {

    public UnknownRoleException(String roleName) {
        super("Unknown role: " + roleName);
    }
}