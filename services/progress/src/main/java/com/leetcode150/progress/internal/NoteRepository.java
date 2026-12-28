package com.leetcode150.progress.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface NoteRepository extends JpaRepository<Note, UUID> {

    List<Note> findByUserIdAndProblemIdOrderByCreatedAtAscIdAsc(UUID userId, UUID problemId);

    Optional<Note> findByIdAndUserId(UUID id, UUID userId);
}
