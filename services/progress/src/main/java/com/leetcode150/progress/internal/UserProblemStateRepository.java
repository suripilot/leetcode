package com.leetcode150.progress.internal;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserProblemStateRepository extends JpaRepository<UserProblemState, UserProblemState.Pk> {

    long countByUserId(UUID userId);

    long countByUserIdAndStatus(UUID userId, ProgressStatus status);
}
