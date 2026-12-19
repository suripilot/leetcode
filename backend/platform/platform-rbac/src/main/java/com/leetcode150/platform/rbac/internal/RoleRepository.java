package com.leetcode150.platform.rbac.internal;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RoleRepository extends JpaRepository<RoleEntity, UUID> {

    Optional<RoleEntity> findByName(String name);

    @Query("""
            select r.name from RoleEntity r
            join UserRoleEntity ur on ur.roleId = r.id
            where ur.userId = :userId
            """)
    java.util.List<String> findRoleNamesByUserId(UUID userId);
}