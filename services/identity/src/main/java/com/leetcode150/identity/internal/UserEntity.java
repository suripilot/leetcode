package com.leetcode150.identity.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users", schema = "identity")
public class UserEntity {

    @Id
    private UUID id;

    @Column(name = "email", nullable = false)
    private String email;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private UserStatus status;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "created_by")
    private String createdBy;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected UserEntity() {
    }

    public static UserEntity pendingVerification(UUID id, String email, String displayName) {
        UserEntity user = new UserEntity();
        user.id = id;
        user.email = email.toLowerCase();
        user.displayName = displayName;
        user.status = UserStatus.PENDING_VERIFICATION;
        Instant now = Instant.now();
        user.createdAt = now;
        user.updatedAt = now;
        user.createdBy = "self-registration";
        user.version = 0;
        return user;
    }

    public static UserEntity bootstrap(UUID id, String email, String displayName) {
        UserEntity user = pendingVerification(id, email, displayName);
        Instant now = Instant.now();
        user.emailVerifiedAt = now;
        user.status = UserStatus.ACTIVE;
        user.createdBy = "bootstrap-admin-initializer";
        return user;
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
        this.status = status;
        this.updatedAt = Instant.now();
    }

    public void markEmailVerified() {
        this.emailVerifiedAt = Instant.now();
        this.status = UserStatus.ACTIVE;
        this.updatedAt = this.emailVerifiedAt;
    }

    public void lockUntil(Instant until) {
        this.lockedUntil = until;
        this.status = UserStatus.LOCKED;
        this.updatedAt = Instant.now();
    }

    public boolean isLockedAt(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    public void unlock() {
        this.lockedUntil = null;
        this.status = this.emailVerifiedAt != null ? UserStatus.ACTIVE : UserStatus.PENDING_VERIFICATION;
        this.updatedAt = Instant.now();
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public Instant getEmailVerifiedAt() {
        return emailVerifiedAt;
    }
}