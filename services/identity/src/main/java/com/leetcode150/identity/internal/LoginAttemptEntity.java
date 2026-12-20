package com.leetcode150.identity.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "login_attempts", schema = "identity")
public class LoginAttemptEntity {

    @Id
    private UUID id;

    @Column(name = "email", nullable = false)
    private String email;

    @Column(name = "success", nullable = false)
    private boolean success;

    @Column(name = "attempted_at", nullable = false, updatable = false)
    private Instant attemptedAt;

    protected LoginAttemptEntity() {
    }

    public static LoginAttemptEntity of(String email, boolean success) {
        LoginAttemptEntity attempt = new LoginAttemptEntity();
        attempt.id = UUID.randomUUID();
        attempt.email = email.toLowerCase();
        attempt.success = success;
        attempt.attemptedAt = Instant.now();
        return attempt;
    }
}