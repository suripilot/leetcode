package com.leetcode150.platform.identity.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "credentials", schema = "identity")
public class CredentialEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "password_updated_at", nullable = false)
    private Instant passwordUpdatedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "version", nullable = false)
    private long version;

    protected CredentialEntity() {
    }

    public static CredentialEntity of(UUID userId, String passwordHash) {
        CredentialEntity c = new CredentialEntity();
        c.id = UUID.randomUUID();
        c.userId = userId;
        c.passwordHash = passwordHash;
        Instant now = Instant.now();
        c.passwordUpdatedAt = now;
        c.createdAt = now;
        c.updatedAt = now;
        c.createdBy = "self-registration";
        c.version = 0;
        return c;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getPasswordHash() {
        return passwordHash;
    }
}