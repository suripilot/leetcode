-- V1: analytics service baseline
CREATE TABLE analytics.event_rollup_daily (
    day        DATE         NOT NULL,
    event_type VARCHAR(120) NOT NULL,
    counter    BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (day, event_type)
);

CREATE TABLE analytics.user_activity_daily (
    user_id     UUID    NOT NULL,
    day         DATE    NOT NULL,
    submissions INTEGER NOT NULL DEFAULT 0,
    solves      INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, day)
);

CREATE TABLE analytics.problem_stats (
    problem_id   UUID PRIMARY KEY,
    submissions  BIGINT       NOT NULL DEFAULT 0,
    acceptances  BIGINT       NOT NULL DEFAULT 0,
    avg_attempts NUMERIC(6, 2),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);