-- V2: per-problem visualization content (brief P3, D5/D6).
-- problem_id is a plain remote reference to learning problem ids — NO foreign
-- key across databases (standing cross-DB rule; brief P3, D6). The primitive
-- reference is same-database, so it stays a real FK to visualization.primitive.
-- Versioning/naming follows the V1 style and the learning.problem_content
-- pattern: PK (problem_id, version), status CHECK, JSONB payload, timestamps.
-- The steps column holds the step array; the served envelope
-- {problemId, primitive, version, steps[]} is assembled by the service and
-- validated against the draft 2020-12 schema (see StepSchemaValidator).
CREATE TABLE visualization.visualization (
    problem_id   UUID NOT NULL,
    version      INTEGER NOT NULL,
    primitive_id UUID NOT NULL REFERENCES visualization.primitive (id),
    status       TEXT NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    steps        JSONB NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (problem_id, version)
);

-- Two Sum walkthrough (brief P3, D5): nums=[2,7,11,15], target=9, rendered
-- with the seeded array-hashmap primitive. Action/target vocabulary comes from
-- the primitive spec (scan/lookup/record; array/hashmap) — the "found" moment
-- is the hit lookup step carrying foundAt/result in its data, per the
-- extend-vocabulary-only-via-primitive-spec rule. All content is original.
INSERT INTO visualization.visualization
    (problem_id, version, primitive_id, status, steps)
VALUES (
    '00000002-0000-4000-8000-00000000002c',
    1,
    '00000000-0000-0000-0000-000000000101',
    'PUBLISHED',
    '[
      {
        "action": "scan",
        "target": "array",
        "data": {
          "index": 0,
          "value": 2,
          "array": [2, 7, 11, 15],
          "target": 9,
          "complement": 7,
          "hashmap": {}
        }
      },
      {
        "action": "lookup",
        "target": "hashmap",
        "data": {
          "key": 7,
          "hashmap": {},
          "hit": false,
          "note": "complement 7 has not been seen yet"
        }
      },
      {
        "action": "record",
        "target": "hashmap",
        "data": {
          "key": 2,
          "position": 0,
          "hashmap": {"2": 0},
          "array": [2, 7, 11, 15]
        }
      },
      {
        "action": "scan",
        "target": "array",
        "data": {
          "index": 1,
          "value": 7,
          "array": [2, 7, 11, 15],
          "target": 9,
          "complement": 2,
          "hashmap": {"2": 0}
        }
      },
      {
        "action": "lookup",
        "target": "hashmap",
        "data": {
          "key": 2,
          "hashmap": {"2": 0},
          "hit": true,
          "foundAt": 0,
          "result": [0, 1],
          "note": "complement 2 was seen at position 0 — the pair is complete"
        }
      }
    ]'::jsonb
);