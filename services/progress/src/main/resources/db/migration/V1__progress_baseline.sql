-- V1: progress service baseline
CREATE TABLE progress.user_problem_state (
    user_id           UUID NOT NULL,
    problem_id        UUID NOT NULL,
    status            TEXT NOT NULL CHECK (status IN ('ATTEMPTED', 'SOLVED', 'REVIEW')),
    attempts          INTEGER NOT NULL DEFAULT 0,
    accepted_count    INTEGER NOT NULL DEFAULT 0,
    last_submitted_at TIMESTAMPTZ,
    solved_at         TIMESTAMPTZ,
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, problem_id)
);

CREATE TABLE progress.streak (
    user_id         UUID PRIMARY KEY,
    current_streak  INTEGER NOT NULL DEFAULT 0,
    longest_streak  INTEGER NOT NULL DEFAULT 0,
    last_active_date DATE,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE progress.topic_mastery (
    user_id       UUID NOT NULL,
    topic_id      UUID NOT NULL,
    mastery_score NUMERIC(5, 2) NOT NULL DEFAULT 0,
    samples       INTEGER NOT NULL DEFAULT 0,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, topic_id)
);