-- V1: visualization service baseline
CREATE TABLE visualization.primitive (
    id         UUID PRIMARY KEY,
    name       TEXT NOT NULL UNIQUE,
    spec       JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

INSERT INTO visualization.primitive (id, name, spec) VALUES (
    '00000000-0000-0000-0000-000000000101',
    'array-hashmap',
    '{"type": "array-hashmap", "description": "Walk an array once while recording seen values in a hash map", "steps": [{"action": "scan", "target": "array"}, {"action": "lookup", "target": "hashmap"}, {"action": "record", "target": "hashmap"}]}'::jsonb
);