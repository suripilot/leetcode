package com.leetcode150.learning.internal;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProblemContentRepository extends JpaRepository<ProblemContentEntity, ProblemContentEntity.Pk> {

    Optional<ProblemContentEntity> findByProblemIdAndStatus(UUID problemId, ContentStatus status);
}