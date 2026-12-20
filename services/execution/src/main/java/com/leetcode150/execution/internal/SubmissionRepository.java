package com.leetcode150.execution.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubmissionRepository extends JpaRepository<Submission, UUID> {

    Optional<Submission> findByIdAndUserId(UUID id, UUID userId);

    Page<Submission> findByUserIdOrderByCreatedAtDescIdDesc(UUID userId, Pageable pageable);

    Page<Submission> findByUserIdAndProblemIdOrderByCreatedAtDescIdDesc(UUID userId, UUID problemId,
            Pageable pageable);

    /**
     * Startup recovery (brief P4, decision D3): a single worker instance owns
     * the queue (ADR-010 §2), so any row still RUNNING after a restart is
     * reverted to QUEUED.
     */
    @Modifying
    @Query("UPDATE Submission s SET s.status = 'QUEUED', s.startedAt = NULL WHERE s.status = 'RUNNING'")
    int revertRunningToQueued();

    /**
     * Claims a batch of QUEUED rows (brief P4, decision D3). FOR UPDATE SKIP
     * LOCKED makes concurrent claims safe; the caller must run this inside a
     * transaction and flip the rows to RUNNING in the same transaction.
     */
    @Query(value = """
            SELECT * FROM execution.submission
            WHERE status = 'QUEUED'
            ORDER BY created_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<Submission> claimQueued(@Param("limit") int limit);
}
