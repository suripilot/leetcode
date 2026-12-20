package com.leetcode150.learning.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "problem", schema = "learning")
public class ProblemEntity {

    @Id
    private UUID id;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "slug", nullable = false, unique = true)
    private String slug;

    @Enumerated(EnumType.STRING)
    @Column(name = "difficulty", nullable = false, length = 32)
    private ProblemDifficulty difficulty;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(name = "position", nullable = false, unique = true)
    private int position;

    @Column(name = "source_url")
    private String sourceUrl;

    @Column(name = "retrieved_at")
    private LocalDate retrievedAt;

    @Column(name = "published", nullable = false)
    private boolean published;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ProblemEntity() {
    }

    public ProblemEntity(UUID id, String title, String slug, ProblemDifficulty difficulty,
                         UUID categoryId, int position, String sourceUrl) {
        this.id = id;
        this.title = title;
        this.slug = slug;
        this.difficulty = difficulty;
        this.categoryId = categoryId;
        this.position = position;
        this.sourceUrl = sourceUrl;
    }

    public UUID getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getSlug() {
        return slug;
    }

    public ProblemDifficulty getDifficulty() {
        return difficulty;
    }

    public UUID getCategoryId() {
        return categoryId;
    }

    public int getPosition() {
        return position;
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public LocalDate getRetrievedAt() {
        return retrievedAt;
    }

    public boolean isPublished() {
        return published;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}