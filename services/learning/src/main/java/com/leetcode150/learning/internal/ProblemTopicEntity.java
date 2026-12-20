package com.leetcode150.learning.internal;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

@Entity
@Table(name = "problem_topic", schema = "learning")
@IdClass(ProblemTopicEntity.Pk.class)
public class ProblemTopicEntity {

    @Id
    @Column(name = "problem_id")
    private UUID problemId;

    @Id
    @Column(name = "topic_id")
    private UUID topicId;

    protected ProblemTopicEntity() {
    }

    public UUID getProblemId() {
        return problemId;
    }

    public UUID getTopicId() {
        return topicId;
    }

    public static class Pk implements Serializable {

        private UUID problemId;
        private UUID topicId;

        public Pk() {
        }

        public Pk(UUID problemId, UUID topicId) {
            this.problemId = problemId;
            this.topicId = topicId;
        }

        public UUID getProblemId() {
            return problemId;
        }

        public void setProblemId(UUID problemId) {
            this.problemId = problemId;
        }

        public UUID getTopicId() {
            return topicId;
        }

        public void setTopicId(UUID topicId) {
            this.topicId = topicId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Pk other)) {
                return false;
            }
            return Objects.equals(problemId, other.problemId)
                    && Objects.equals(topicId, other.topicId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(problemId, topicId);
        }
    }
}