package com.leetcode150.common.web;

import java.util.Set;
import java.util.UUID;

public record CurrentUserPrincipal(UUID userId, Set<String> roles, Set<String> permissions) {
}