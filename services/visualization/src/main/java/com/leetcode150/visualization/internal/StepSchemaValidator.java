package com.leetcode150.visualization.internal;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.networknt.schema.InputFormat;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;

import tools.jackson.databind.ObjectMapper;

/**
 * Validates a visualization step sequence (brief P3, D5) in two layers:
 * <ol>
 *   <li>structural validation against the draft 2020-12 JSON Schema resource —
 *       envelope {@code {problemId, primitive, version, steps[]}}, per-step
 *       {@code {action, target, data}};</li>
 *   <li>vocabulary validation — every step's action/target must appear in the
 *       primitive spec; vocabularies are extended ONLY via the primitive spec,
 *       never ad-hoc.</li>
 * </ol>
 * The envelope is taken as a plain map so malformed shapes (non-array steps,
 * missing fields, wrong data types) reach the schema instead of being
 * pre-filtered by Java types.
 */
@Component
public class StepSchemaValidator {

    private static final String SCHEMA_RESOURCE = "/schema/step-sequence-2020-12.json";

    private final JsonSchema schema;
    private final ObjectMapper objectMapper;

    public StepSchemaValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        JsonSchemaFactory factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
        try (InputStream schemaStream = StepSchemaValidator.class.getResourceAsStream(SCHEMA_RESOURCE)) {
            if (schemaStream == null) {
                throw new IllegalStateException("step sequence schema resource missing: " + SCHEMA_RESOURCE);
            }
            this.schema = factory.getSchema(schemaStream);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read step sequence schema resource", e);
        }
    }

    public void validate(Map<String, Object> envelope, Map<String, Object> primitiveSpec) {
        Set<ValidationMessage> schemaErrors =
                schema.validate(objectMapper.writeValueAsString(envelope), InputFormat.JSON);
        if (!schemaErrors.isEmpty()) {
            throw new StepSchemaException("step sequence failed schema validation: " + schemaErrors);
        }
        validateVocabulary(envelope, primitiveSpec);
    }

    private void validateVocabulary(Map<String, Object> envelope, Map<String, Object> primitiveSpec) {
        Set<String> allowedActions = new HashSet<>();
        Set<String> allowedTargets = new HashSet<>();
        if (primitiveSpec != null && primitiveSpec.get("steps") instanceof List<?> specSteps) {
            for (Object entry : specSteps) {
                if (entry instanceof Map<?, ?> specEntry) {
                    if (specEntry.get("action") instanceof String action) {
                        allowedActions.add(action);
                    }
                    if (specEntry.get("target") instanceof String target) {
                        allowedTargets.add(target);
                    }
                }
            }
        }
        if (allowedActions.isEmpty() || allowedTargets.isEmpty()) {
            throw new StepSchemaException("primitive spec defines no action/target vocabulary");
        }
        // Schema validation already guaranteed steps is an array of objects
        // with string action/target; re-check the vocabulary membership here.
        if (envelope.get("steps") instanceof List<?> steps) {
            for (Object step : steps) {
                if (step instanceof Map<?, ?> stepMap) {
                    Object action = stepMap.get("action");
                    if (!(action instanceof String actionName) || !allowedActions.contains(actionName)) {
                        throw new StepSchemaException("step uses unknown action: " + action);
                    }
                    Object target = stepMap.get("target");
                    if (!(target instanceof String targetName) || !allowedTargets.contains(targetName)) {
                        throw new StepSchemaException("step uses unknown target: " + target);
                    }
                }
            }
        }
    }
}