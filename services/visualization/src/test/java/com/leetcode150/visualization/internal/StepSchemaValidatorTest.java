package com.leetcode150.visualization.internal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Brief P3, decision D5: malformed step sequences must be rejected —
 * unknown action, unknown target, malformed step data, missing required
 * fields, non-array steps (plus the spec-vocabulary guard).
 */
class StepSchemaValidatorTest {

    private static final UUID PROBLEM_ID =
            UUID.fromString("00000002-0000-4000-8000-00000000002c");

    private StepSchemaValidator validator;

    @BeforeEach
    void setUp() {
        validator = new StepSchemaValidator(new ObjectMapper());
    }

    /** The seeded array-hashmap primitive spec (visualization V1 seed). */
    private Map<String, Object> arrayHashmapSpec() {
        return Map.of(
                "type", "array-hashmap",
                "description", "Walk an array once while recording seen values in a hash map",
                "steps", List.of(
                        Map.of("action", "scan", "target", "array"),
                        Map.of("action", "lookup", "target", "hashmap"),
                        Map.of("action", "record", "target", "hashmap")));
    }

    private Map<String, Object> envelope(List<Map<String, Object>> steps) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("problemId", PROBLEM_ID.toString());
        envelope.put("primitive", "array-hashmap");
        envelope.put("version", 1);
        envelope.put("steps", steps);
        return envelope;
    }

    private Map<String, Object> step(String action, String target, Map<String, Object> data) {
        Map<String, Object> step = new LinkedHashMap<>();
        step.put("action", action);
        step.put("target", target);
        step.put("data", data);
        return step;
    }

    @Test
    void seededWalkthroughShapeValidates() {
        List<Map<String, Object>> steps = List.of(
                step("scan", "array", Map.of("index", 0, "value", 2)),
                step("lookup", "hashmap", Map.of("key", 7, "hit", false)),
                step("record", "hashmap", Map.of("key", 2, "position", 0)));

        assertDoesNotThrow(() -> validator.validate(envelope(steps), arrayHashmapSpec()));
    }

    @Test
    void unknownActionIsRejected() {
        List<Map<String, Object>> steps = List.of(step("teleport", "array", Map.of()));

        StepSchemaException exception = assertThrows(StepSchemaException.class,
                () -> validator.validate(envelope(steps), arrayHashmapSpec()));
        assertTrue(exception.getMessage().contains("unknown action"));
    }

    @Test
    void unknownTargetIsRejected() {
        List<Map<String, Object>> steps = List.of(step("scan", "stack", Map.of()));

        StepSchemaException exception = assertThrows(StepSchemaException.class,
                () -> validator.validate(envelope(steps), arrayHashmapSpec()));
        assertTrue(exception.getMessage().contains("unknown target"));
    }

    @Test
    void malformedStepDataIsRejected() {
        Map<String, Object> stepWithScalarData = new LinkedHashMap<>();
        stepWithScalarData.put("action", "scan");
        stepWithScalarData.put("target", "array");
        stepWithScalarData.put("data", "not-an-object");
        Map<String, Object> envelope = envelope(List.of());
        envelope.put("steps", List.of(stepWithScalarData));

        assertThrows(StepSchemaException.class,
                () -> validator.validate(envelope, arrayHashmapSpec()));
    }

    @Test
    void stepMissingRequiredFieldIsRejected() {
        Map<String, Object> stepWithoutData = new LinkedHashMap<>();
        stepWithoutData.put("action", "scan");
        stepWithoutData.put("target", "array");
        Map<String, Object> envelope = envelope(List.of());
        envelope.put("steps", List.of(stepWithoutData));

        assertThrows(StepSchemaException.class,
                () -> validator.validate(envelope, arrayHashmapSpec()));
    }

    @Test
    void nonArrayStepsIsRejected() {
        Map<String, Object> envelope = envelope(List.of());
        envelope.put("steps", "scan-lookup-record");

        assertThrows(StepSchemaException.class,
                () -> validator.validate(envelope, arrayHashmapSpec()));
    }

    @Test
    void envelopeMissingRequiredFieldIsRejected() {
        Map<String, Object> envelope = envelope(List.of(step("scan", "array", Map.of())));
        envelope.remove("version");

        assertThrows(StepSchemaException.class,
                () -> validator.validate(envelope, arrayHashmapSpec()));
    }

    @Test
    void primitiveSpecWithoutVocabularyIsRejected() {
        List<Map<String, Object>> steps = List.of(step("scan", "array", Map.of()));
        Map<String, Object> specWithoutSteps = Map.of("type", "mystery");

        StepSchemaException exception = assertThrows(StepSchemaException.class,
                () -> validator.validate(envelope(steps), specWithoutSteps));
        assertTrue(exception.getMessage().contains("no action/target vocabulary"));
    }
}