package com.leetcode150.learning.internal;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leetcode150.learning.api.ProblemDetailResponse;
import com.leetcode150.learning.api.PublishedContent;
import com.leetcode150.learning.api.TopicResponse;

@Service
public class ProblemDetailService {

    // Request-scoped INFO line: the ECS console layout stamps it with the MDC
    // correlationId/traceId (common-web TracingMdcFilter) — P2.5 precedent
    // (identity AuthService), brief P3 AC6 log leg.
    private static final Logger log = LoggerFactory.getLogger(ProblemDetailService.class);

    private final ProblemRepository problemRepository;
    private final TopicRepository topicRepository;
    private final ProblemContentRepository problemContentRepository;
    private final HiddenTestCaseStripper testCaseStripper;

    public ProblemDetailService(ProblemRepository problemRepository,
                                TopicRepository topicRepository,
                                ProblemContentRepository problemContentRepository,
                                HiddenTestCaseStripper testCaseStripper) {
        this.problemRepository = problemRepository;
        this.topicRepository = topicRepository;
        this.problemContentRepository = problemContentRepository;
        this.testCaseStripper = testCaseStripper;
    }

    @Transactional(readOnly = true)
    public ProblemDetailResponse detail(String slug) {
        ProblemEntity problem = problemRepository.findBySlug(slug)
                .orElseThrow(() -> new ProblemNotFoundException(slug));

        List<TopicResponse> topics = topicRepository.findTopicsForProblem(problem.getId()).stream()
                .map(topic -> new TopicResponse(topic.getName(), topic.getSlug()))
                .toList();

        PublishedContent content = problemContentRepository
                .findByProblemIdAndStatus(problem.getId(), ContentStatus.PUBLISHED)
                .map(this::toPublishedContent)
                .orElse(null);

        log.info("Served problem detail slug={} contentVersion={}",
                slug, content == null ? null : content.version());

        return new ProblemDetailResponse(
                problem.getId(),
                problem.getTitle(),
                problem.getSlug(),
                problem.getDifficulty().name(),
                problem.getCategoryId(),
                problem.getPosition(),
                problem.getSourceUrl(),
                topics,
                content);
    }

    private PublishedContent toPublishedContent(ProblemContentEntity entity) {
        return new PublishedContent(
                entity.getVersion(),
                entity.getExplanation(),
                entity.getApproaches(),
                entity.getExecutionTrace(),
                entity.getComplexityComparison(),
                testCaseStripper.stripHidden(entity.getTestCases()),
                entity.getKnowledgeChecks(),
                entity.getVisualization());
    }
}