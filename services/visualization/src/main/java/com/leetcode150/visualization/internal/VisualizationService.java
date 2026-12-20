package com.leetcode150.visualization.internal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leetcode150.visualization.api.PrimitiveResponse;
import com.leetcode150.visualization.api.StepSequenceResponse;
import com.leetcode150.visualization.api.VisualizationSummary;

@Service
public class VisualizationService {

    // Request-scoped INFO line: the ECS console layout stamps it with the MDC
    // correlationId/traceId (common-web TracingMdcFilter) — P2.5 precedent
    // (identity AuthService), brief P3 AC6 log leg.
    private static final Logger log = LoggerFactory.getLogger(VisualizationService.class);

    private final PrimitiveRepository primitiveRepository;
    private final VisualizationRepository visualizationRepository;
    private final StepSchemaValidator stepSchemaValidator;

    public VisualizationService(PrimitiveRepository primitiveRepository,
                                VisualizationRepository visualizationRepository,
                                StepSchemaValidator stepSchemaValidator) {
        this.primitiveRepository = primitiveRepository;
        this.visualizationRepository = visualizationRepository;
        this.stepSchemaValidator = stepSchemaValidator;
    }

    @Transactional(readOnly = true)
    public List<PrimitiveResponse> listPrimitives() {
        return primitiveRepository.findAllByOrderByNameAsc().stream()
                .map(primitive -> new PrimitiveResponse(primitive.getName(), primitive.getSpec()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<VisualizationSummary> listSummaries() {
        Map<UUID, String> primitiveNames = primitiveRepository.findAll().stream()
                .collect(Collectors.toMap(PrimitiveEntity::getId, PrimitiveEntity::getName));
        return visualizationRepository.findByStatusOrderByProblemIdAsc(ContentStatus.PUBLISHED).stream()
                .map(entity -> new VisualizationSummary(
                        entity.getProblemId(),
                        primitiveNames.get(entity.getPrimitiveId()),
                        entity.getVersion(),
                        entity.getSteps().size()))
                .toList();
    }

    @Transactional(readOnly = true)
    public StepSequenceResponse steps(UUID problemId) {
        VisualizationEntity entity = visualizationRepository
                .findByProblemIdAndStatus(problemId, ContentStatus.PUBLISHED)
                .orElseThrow(() -> new VisualizationNotFoundException(problemId));
        PrimitiveEntity primitive = primitiveRepository.findById(entity.getPrimitiveId())
                .orElseThrow(() -> new IllegalStateException(
                        "primitive " + entity.getPrimitiveId() + " missing for problem " + problemId));

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("problemId", problemId.toString());
        envelope.put("primitive", primitive.getName());
        envelope.put("version", entity.getVersion());
        envelope.put("steps", entity.getSteps());
        stepSchemaValidator.validate(envelope, primitive.getSpec());

        log.info("Served {} validated visualization steps for problem {}",
                entity.getSteps().size(), problemId);

        return new StepSequenceResponse(problemId, primitive.getName(), entity.getVersion(),
                entity.getSteps());
    }
}