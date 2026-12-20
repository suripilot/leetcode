package com.leetcode150.rbac.internal;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "audit_events", schema = "rbac")
public class AuditEventEntity {

    @Id
    private UUID id;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(name = "action", nullable = false, length = 120)
    private String action;

    @Column(name = "target", length = 255)
    private String target;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "detail")
    private Map<String, Object> detail;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected AuditEventEntity() {
    }

    public static AuditEventEntity of(UUID actorId, String action, String target, Map<String, Object> detail) {
        AuditEventEntity event = new AuditEventEntity();
        event.id = UUID.randomUUID();
        event.actorId = actorId;
        event.action = action;
        event.target = target;
        event.detail = detail;
        event.occurredAt = Instant.now();
        return event;
    }

    public UUID getId() {
        return id;
    }

    public UUID getActorId() {
        return actorId;
    }

    public String getAction() {
        return action;
    }

    public String getTarget() {
        return target;
    }
}