-- V3: bookmarks, notes, consumer dedupe (brief P4b, decision D7).
-- problem_id / user_id are REMOTE ids (learning and identity own them):
-- no cross-DB foreign keys, no cross-DB reads.

CREATE TABLE progress.bookmark (
    user_id    UUID NOT NULL,
    problem_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, problem_id)
);

CREATE TABLE progress.note (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL,
    problem_id UUID NOT NULL,
    body       TEXT NOT NULL CHECK (char_length(body) BETWEEN 1 AND 4000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_note_user_problem ON progress.note (user_id, problem_id);

-- At-least-once consumer contract: one row per processed submission.completed
-- eventId; the INSERT ... ON CONFLICT DO NOTHING runs in the SAME transaction
-- as the state/streak updates (decision D7).
CREATE TABLE progress.consumer_dedup (
    event_id     UUID PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
