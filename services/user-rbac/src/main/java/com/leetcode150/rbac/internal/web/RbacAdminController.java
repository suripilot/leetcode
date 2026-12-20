package com.leetcode150.rbac.internal.web;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leetcode150.common.web.CurrentUser;
import com.leetcode150.common.web.CurrentUserPrincipal;
import com.leetcode150.rbac.internal.PermissionRepository;
import com.leetcode150.rbac.internal.RoleAssignmentService;
import com.leetcode150.rbac.internal.RoleRepository;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/admin/rbac")
public class RbacAdminController {

    private final RoleAssignmentService roleAssignmentService;
    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;

    RbacAdminController(RoleAssignmentService roleAssignmentService,
                        RoleRepository roleRepository,
                        PermissionRepository permissionRepository) {
        this.roleAssignmentService = roleAssignmentService;
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public List<RoleView> roles() {
        return roleRepository.findAll(Sort.by("name")).stream()
                .map(role -> new RoleView(role.getId(), role.getName(), role.getDescription()))
                .toList();
    }

    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public List<PermissionView> permissions() {
        return permissionRepository.findAll(Sort.by("name")).stream()
                .map(permission -> new PermissionView(permission.getId(), permission.getName(),
                        permission.getDescription()))
                .toList();
    }

    @GetMapping("/users/{userId}/roles")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public UserRoleSnapshot userRoles(@PathVariable UUID userId) {
        return roleAssignmentService.snapshot(userId);
    }

    @PostMapping("/users/{userId}/roles")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    public UserRoleSnapshot assign(@PathVariable UUID userId,
                                   @Valid @RequestBody AssignRoleRequest request,
                                   @CurrentUser CurrentUserPrincipal principal) {
        return roleAssignmentService.assign(userId, request.role(), principal.userId(), "admin");
    }

    @DeleteMapping("/users/{userId}/roles/{roleName}")
    @PreAuthorize("hasAuthority('ROLE_MANAGE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID userId,
                       @PathVariable String roleName,
                       @CurrentUser CurrentUserPrincipal principal) {
        roleAssignmentService.revoke(userId, roleName, principal.userId());
    }
}