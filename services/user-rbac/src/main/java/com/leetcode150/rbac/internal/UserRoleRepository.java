package com.leetcode150.rbac.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserRoleRepository extends JpaRepository<UserRoleEntity, UserRoleEntity.Pk> {

    boolean existsByUserIdAndRoleId(UUID userId, UUID roleId);

    @Query(value = """
            select p.name
            from rbac.permissions p
            join rbac.role_permissions rp on rp.permission_id = p.id
            join rbac.user_roles ur on ur.role_id = rp.role_id
            where ur.user_id = :userId
            """, nativeQuery = true)
    List<String> findPermissionNamesByUserId(UUID userId);
}