package com.leetcode150.learning.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CategoryRepository extends JpaRepository<CategoryEntity, UUID> {

    List<CategoryEntity> findAllByOrderByPositionAsc();

    @Query("""
            select p.categoryId, count(p)
            from ProblemEntity p
            group by p.categoryId
            """)
    List<Object[]> countProblemsPerCategory();
}