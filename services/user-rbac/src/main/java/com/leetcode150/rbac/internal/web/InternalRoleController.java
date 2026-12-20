package com.leetcode150.rbac.internal.web;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.leetcode150.rbac.internal.RoleAssignmentService;

@RestController
@RequestMapping("/internal/v1/users/{userId}/roles")
public class InternalRoleController {

    private final RoleAssignmentService roleAssignmentService;

    InternalRoleController(RoleAssignmentService roleAssignmentService) {
        this.roleAssignmentService = roleAssignmentService;
    }

    @GetMapping
    public UserRoleSnapshot getRoles(@PathVariable UUID userId) {
        return roleAssignmentService.snapshot(userId);
    }

    @PostMapping
    public UserRoleSnapshot assign(@PathVariable UUID userId,
                                   @RequestBody(required = false) AssignRoleRequest request) {
        String role = request == null ? null : request.role();
        return roleAssignmentService.assign(userId, role, null, "internal");
    }
}