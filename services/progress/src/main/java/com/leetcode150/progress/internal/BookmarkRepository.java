package com.leetcode150.progress.internal;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookmarkRepository extends JpaRepository<Bookmark, Bookmark.Pk> {

    /**
     * Idempotent bookmark upsert (brief P4b, decision D7): a repeated POST is a
     * no-op on the existing row, a concurrent duplicate cannot fail the request.
     */
    @Modifying
    @Query(value = """
            INSERT INTO progress.bookmark (user_id, problem_id, created_at)
            VALUES (:userId, :problemId, now())
            ON CONFLICT (user_id, problem_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("userId") UUID userId, @Param("problemId") UUID problemId);

    /**
     * Idempotent bookmark delete: 0 rows when it was not bookmarked, still 204.
     */
    @Modifying
    @Query("DELETE FROM Bookmark b WHERE b.userId = :userId AND b.problemId = :problemId")
    int deleteOwned(@Param("userId") UUID userId, @Param("problemId") UUID problemId);
}
