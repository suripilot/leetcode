package com.leetcode150.learning.internal;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProblemRepository extends JpaRepository<ProblemEntity, UUID> {

    Optional<ProblemEntity> findBySlug(String slug);

    @Query(value = """
            select p.*
            from learning.problem p
            join learning.category c on c.id = p.category_id
            where (:categorySlug is null or c.slug = :categorySlug)
              and (:difficulty is null or p.difficulty = :difficulty)
            order by c.position, p.position
            """,
           countQuery = """
            select count(*)
            from learning.problem p
            join learning.category c on c.id = p.category_id
            where (:categorySlug is null or c.slug = :categorySlug)
              and (:difficulty is null or p.difficulty = :difficulty)
            """,
           nativeQuery = true)
    Page<ProblemEntity> search(@Param("categorySlug") String categorySlug,
                               @Param("difficulty") String difficulty,
                               Pageable pageable);
}