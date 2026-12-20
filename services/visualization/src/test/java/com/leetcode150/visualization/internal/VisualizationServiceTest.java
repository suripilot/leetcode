package com.leetcode150.visualization.internal;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.leetcode150.visualization.api.PrimitiveResponse;
import com.leetcode150.visualization.api.StepSequenceResponse;
import com.leetcode150.visualization.api.VisualizationSummary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VisualizationServiceTest {

    private static final UUID PROBLEM_ID =
            UUID.fromString("00000002-0000-4000-8000-00000000002c");
    private static final UUID PRIMITIVE_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000101");

    private PrimitiveRepository primitiveRepository;
    private VisualizationRepository visualizationRepository;
    private StepSchemaValidator stepSchemaValidator;
    private VisualizationService service;

    @BeforeEach
    void setUp() {
        primitiveRepository = mock(PrimitiveRepository.class);
        visualizationRepository = mock(VisualizationRepository.class);
        stepSchemaValidator = mock(StepSchemaValidator.class);
        service = new VisualizationService(primitiveRepository, visualizationRepository,
                stepSchemaValidator);
    }

    private PrimitiveEntity arrayHashmap() {
        return new PrimitiveEntity(PRIMITIVE_ID, "array-hashmap",
                Map.of("type", "array-hashmap",
                        "steps", List.of(Map.of("action", "scan", "target", "array"))));
    }

    private VisualizationEntity twoSumWalkthrough() {
        return new VisualizationEntity(PROBLEM_ID, 1, PRIMITIVE_ID, ContentStatus.PUBLISHED,
                List.of(Map.of("action", "scan", "target", "array", "data", Map.of("index", 0))));
    }

    @Test
    void listPrimitivesServesNameAndSpec() {
        when(primitiveRepository.findAllByOrderByNameAsc()).thenReturn(List.of(arrayHashmap()));

        List<PrimitiveResponse> primitives = service.listPrimitives();

        assertEquals(1, primitives.size());
        assertEquals("array-hashmap", primitives.get(0).name());
        assertEquals("array-hashmap", primitives.get(0).spec().get("type"));
    }

    @Test
    void listSummariesResolvesPrimitiveNameAndStepCount() {
        when(primitiveRepository.findAll()).thenReturn(List.of(arrayHashmap()));
        when(visualizationRepository.findByStatusOrderByProblemIdAsc(ContentStatus.PUBLISHED))
                .thenReturn(List.of(twoSumWalkthrough()));

        List<VisualizationSummary> summaries = service.listSummaries();

        assertEquals(1, summaries.size());
        assertEquals(PROBLEM_ID, summaries.get(0).problemId());
        assertEquals("array-hashmap", summaries.get(0).primitive());
        assertEquals(1, summaries.get(0).version());
        assertEquals(1, summaries.get(0).stepCount());
    }

    @Test
    void stepsValidatesTheEnvelopeBeforeServing() {
        when(visualizationRepository.findByProblemIdAndStatus(PROBLEM_ID, ContentStatus.PUBLISHED))
                .thenReturn(Optional.of(twoSumWalkthrough()));
        when(primitiveRepository.findById(PRIMITIVE_ID)).thenReturn(Optional.of(arrayHashmap()));

        StepSequenceResponse response = service.steps(PROBLEM_ID);

        assertEquals(PROBLEM_ID, response.problemId());
        assertEquals("array-hashmap", response.primitive());
        assertEquals(1, response.version());
        assertEquals(1, response.steps().size());
        verify(stepSchemaValidator).validate(any(), any());
    }

    @Test
    void stepsForUnknownProblemThrowsNotFound() {
        when(visualizationRepository.findByProblemIdAndStatus(PROBLEM_ID, ContentStatus.PUBLISHED))
                .thenReturn(Optional.empty());

        assertThrows(VisualizationNotFoundException.class, () -> service.steps(PROBLEM_ID));
    }

    @Test
    void stepsPropagatesSchemaFailure() {
        when(visualizationRepository.findByProblemIdAndStatus(PROBLEM_ID, ContentStatus.PUBLISHED))
                .thenReturn(Optional.of(twoSumWalkthrough()));
        when(primitiveRepository.findById(PRIMITIVE_ID)).thenReturn(Optional.of(arrayHashmap()));
        doThrow(new StepSchemaException("malformed")).when(stepSchemaValidator).validate(any(), any());

        assertThrows(StepSchemaException.class, () -> service.steps(PROBLEM_ID));
    }
}