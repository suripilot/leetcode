package com.leetcode150.visualization.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface VisualizationRepository extends JpaRepository<VisualizationEntity, VisualizationEntity.Pk> {

    List<VisualizationEntity> findByStatusOrderByProblemIdAsc(ContentStatus status);

    Optional<VisualizationEntity> findByProblemIdAndStatus(UUID problemId, ContentStatus status);
}