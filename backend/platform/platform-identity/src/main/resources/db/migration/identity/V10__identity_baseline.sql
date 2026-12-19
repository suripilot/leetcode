-- V10: identity module baseline
CREATE TABLE identity.users (
    id                  UUID PRIMARY KEY,
    email               VARCHAR(320) NOT NULL,
    display_name        VARCHAR(120) NOT NULL,
    status              VARCHAR(32)  NOT NULL,
    email_verified_at   TIMESTAMPTZ,
    locked_until        TIMESTAMPTZ,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by          VARCHAR(120),
    version             BIGINT       NOT NULL DEFAULT 0,
    deleted_at          TIMESTAMPTZ
);
CREATE UNIQUE INDEX uq_users_email ON identity.users (lower(email)) WHERE deleted_at IS NULL;

CREATE TABLE identity.credentials (
    id                  UUID PRIMARY KEY,
    user_id             UUID         NOT NULL REFERENCES identity.users (id),
    password_hash       VARCHAR(255) NOT NULL,
    password_updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by          VARCHAR(120),
    version             BIGINT       NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_credentials_user ON identity.credentials (user_id);

CREATE TABLE identity.refresh_tokens (
    id             UUID PRIMARY KEY,
    user_id        UUID         NOT NULL REFERENCES identity.users (id),
    token_hash     VARCHAR(64)  NOT NULL,
    issued_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at     TIMESTAMPTZ  NOT NULL,
    rotated_from   UUID REFERENCES identity.refresh_tokens (id),
    revoked_at     TIMESTAMPTZ
);
CREATE UNIQUE INDEX uq_refresh_tokens_hash ON identity.refresh_tokens (token_hash);
CREATE INDEX idx_refresh_tokens_user ON identity.refresh_tokens (user_id);

CREATE TABLE identity.email_verification (
    id          UUID PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES identity.users (id),
    token_hash  VARCHAR(64) NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ
);
CREATE UNIQUE INDEX uq_email_verification_hash ON identity.email_verification (token_hash);

CREATE TABLE identity.login_attempts (
    id           UUID PRIMARY KEY,
    email        VARCHAR(320) NOT NULL,
    success      BOOLEAN      NOT NULL,
    attempted_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_login_attempts_email_time ON identity.login_attempts (lower(email), attempted_at);