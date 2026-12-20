package com.leetcode150.learning.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TopicRepository extends JpaRepository<TopicEntity, UUID> {

    @Query("""
            select t
            from ProblemTopicEntity pt
            join TopicEntity t on t.id = pt.topicId
            where pt.problemId = :problemId
            order by t.name
            """)
    List<TopicEntity> findTopicsForProblem(UUID problemId);
}