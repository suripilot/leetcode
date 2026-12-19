package com.leetcode150.platform.identity.internal;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LoginAttemptRepository extends JpaRepository<LoginAttemptEntity, UUID> {

    @Query("""
            select count(a) from LoginAttemptEntity a
            where a.email = :email and a.success = false and a.attemptedAt >= :since
            """)
    long countRecentFailures(String email, Instant since);
}