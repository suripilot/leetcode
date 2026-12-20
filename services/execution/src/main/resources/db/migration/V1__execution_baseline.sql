-- V1: execution service baseline (brief P4, decision D1; ADR-010 §2).
-- problem_id is a REMOTE id (learning owns problems) — no cross-DB FK.
CREATE TABLE execution.submission (
    id              UUID PRIMARY KEY,
    user_id         UUID NOT NULL,
    problem_id      UUID NOT NULL,
    mode            VARCHAR(8) NOT NULL CHECK (mode IN ('RUN', 'SUBMIT')),
    language        VARCHAR(16) NOT NULL,
    code            TEXT NOT NULL,
    status          VARCHAR(16) NOT NULL DEFAULT 'QUEUED'
                    CHECK (status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED')),
    verdict         VARCHAR(32),
    visible_results JSONB,
    message         TEXT,
    correlation_id  VARCHAR(64),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    started_at      TIMESTAMPTZ,
    completed_at    TIMESTAMPTZ
);

CREATE INDEX idx_submission_queued ON execution.submission (created_at) WHERE status = 'QUEUED';
CREATE INDEX idx_submission_user_problem ON execution.submission (user_id, problem_id, created_at DESC);
