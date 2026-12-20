package com.leetcode150.identity.internal;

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
        return of(userId, passwordHash, "self-registration");
    }

    public static CredentialEntity of(UUID userId, String passwordHash, String createdBy) {
        CredentialEntity credential = new CredentialEntity();
        credential.id = UUID.randomUUID();
        credential.userId = userId;
        credential.passwordHash = passwordHash;
        Instant now = Instant.now();
        credential.passwordUpdatedAt = now;
        credential.createdAt = now;
        credential.updatedAt = now;
        credential.createdBy = createdBy;
        credential.version = 0;
        return credential;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getPasswordHash() {
        return passwordHash;
    }
}