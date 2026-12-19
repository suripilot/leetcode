CREATE TABLE learning.category (
    id          UUID PRIMARY KEY,
    name        TEXT NOT NULL UNIQUE,
    slug        TEXT NOT NULL UNIQUE,
    position    INTEGER NOT NULL UNIQUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE learning.problem (
    id           UUID PRIMARY KEY,
    title        TEXT NOT NULL,
    slug         TEXT NOT NULL UNIQUE,
    difficulty   TEXT NOT NULL CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    category_id  UUID NOT NULL REFERENCES learning.category (id),
    position     INTEGER NOT NULL UNIQUE,
    source_url   TEXT,
    retrieved_at DATE,
    published    BOOLEAN NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_problem_category ON learning.problem (category_id);
CREATE INDEX idx_problem_difficulty ON learning.problem (difficulty);

CREATE TABLE learning.topic (
    id         UUID PRIMARY KEY,
    name       TEXT NOT NULL UNIQUE,
    slug       TEXT NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE learning.problem_topic (
    problem_id UUID NOT NULL REFERENCES learning.problem (id) ON DELETE CASCADE,
    topic_id   UUID NOT NULL REFERENCES learning.topic (id) ON DELETE CASCADE,
    PRIMARY KEY (problem_id, topic_id)
);

CREATE TABLE learning.problem_content (
    problem_id            UUID NOT NULL REFERENCES learning.problem (id) ON DELETE CASCADE,
    version               INTEGER NOT NULL,
    status                TEXT NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    explanation           JSONB NOT NULL,
    approaches            JSONB NOT NULL,
    execution_trace       JSONB,
    complexity_comparison JSONB,
    test_cases            JSONB NOT NULL,
    knowledge_checks      JSONB NOT NULL,
    visualization         JSONB,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (problem_id, version)
);

CREATE UNIQUE INDEX idx_problem_content_published
    ON learning.problem_content (problem_id)
    WHERE status = 'PUBLISHED';