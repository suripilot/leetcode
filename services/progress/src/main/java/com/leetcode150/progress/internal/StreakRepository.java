package com.leetcode150.progress.internal;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StreakRepository extends JpaRepository<Streak, UUID> {
}
