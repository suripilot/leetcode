-- V1: notification service baseline
CREATE TABLE notification.message (
    id         UUID PRIMARY KEY,
    user_id    UUID         NOT NULL,
    channel    TEXT         NOT NULL CHECK (channel IN ('EMAIL', 'IN_APP')),
    template   VARCHAR(120) NOT NULL,
    subject    VARCHAR(255),
    body       TEXT,
    status     TEXT         NOT NULL CHECK (status IN ('QUEUED', 'SENT', 'FAILED')),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at    TIMESTAMPTZ
);
CREATE INDEX idx_message_user ON notification.message (user_id, created_at);

CREATE TABLE notification.preference (
    user_id        UUID PRIMARY KEY,
    email_enabled  BOOLEAN NOT NULL DEFAULT TRUE,
    in_app_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);