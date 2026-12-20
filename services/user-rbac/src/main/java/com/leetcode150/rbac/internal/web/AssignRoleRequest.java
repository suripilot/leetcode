package com.leetcode150.rbac.internal.web;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AssignRoleRequest(@NotBlank @Size(max = 64) String role) {
}