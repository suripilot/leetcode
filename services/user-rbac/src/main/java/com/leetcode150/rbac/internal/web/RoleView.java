package com.leetcode150.rbac.internal.web;

import java.util.UUID;

public record RoleView(UUID id, String name, String description) {
}