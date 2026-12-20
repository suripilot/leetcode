package com.leetcode150.execution.internal.worker;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.exception.NotFoundException;
import com.leetcode150.common.events.OutboxEventWriter;
import com.leetcode150.common.events.SubmissionCompletedEvent;
import com.leetcode150.common.web.CorrelationIds;
import com.leetcode150.execution.internal.JudgedContent;
import com.leetcode150.execution.internal.JudgedTestCase;
import com.leetcode150.execution.internal.LearningJudgingClient;
import com.leetcode150.execution.internal.Submission;
import com.leetcode150.execution.internal.SubmissionMode;
import com.leetcode150.execution.internal.SubmissionRepository;
import com.leetcode150.execution.internal.SubmissionStatus;

import io.micrometer.core.instrument.MeterRegistry;
import tools.jackson.databind.ObjectMapper;

/**
 * The judging loop (brief P4, decision D3; ADR-010 §2 — closes finding F4a):
 * a {@link SmartLifecycle} poller that keeps the worker JVM alive (the
 * container shows {@code Running}, never {@code Exited(0)}), performs the
 * startup recovery pass ({@code RUNNING} → {@code QUEUED}), fails fast and
 * loudly (non-zero exit) when its prerequisites are missing, claims batches
 * of QUEUED rows ({@code FOR UPDATE SKIP LOCKED}), judges each through the
 * hardened sandbox, and persists the verdict + the {@code
 * SubmissionCompletedEvent} outbox row in ONE transaction. Infrastructure
 * failures end the submission {@code FAILED} with no outbox row.
 *
 * <p>
 * Graceful shutdown (D3 step 5): {@code stop()} clears the running flag, so
 * unclaimed rows of the in-flight batch are reverted to QUEUED; a row mid
 * execution is allowed to finish (bounded by the wall-clock budgets) — if the
 * container is SIGKILLed first, the next startup's recovery pass reverts it.
 */
@Profile("worker")
@Component
public class SubmissionWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(SubmissionWorker.class);

    static final String SUBMISSIONS_COUNTER = "leetcode150.execution.submissions";

    private static final String SUPPORTED_LANGUAGE = "java";

    private final SubmissionRepository submissionRepository;
    private final SandboxRunner sandboxRunner;
    private final LearningJudgingClient judgingClient;
    private final OutboxEventWriter outboxEventWriter;
    private final ExecutionProperties properties;
    private final DockerClient dockerClient;
    private final MeterRegistry meterRegistry;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    private volatile boolean running;
    private Thread pollThread;

    public SubmissionWorker(SubmissionRepository submissionRepository, SandboxRunner sandboxRunner,
            LearningJudgingClient judgingClient, OutboxEventWriter outboxEventWriter,
            ExecutionProperties properties, DockerClient dockerClient, MeterRegistry meterRegistry,
            ObjectMapper objectMapper, PlatformTransactionManager transactionManager) {
        this.submissionRepository = submissionRepository;
        this.sandboxRunner = sandboxRunner;
        this.judgingClient = judgingClient;
        this.outboxEventWriter = outboxEventWriter;
        this.properties = properties;
        this.dockerClient = dockerClient;
        this.meterRegistry = meterRegistry;
        this.objectMapper = objectMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public void start() {
        startupRecovery();
        preflight();
        running = true;
        pollThread = new Thread(this::pollLoop, "execution-worker-poll");
        pollThread.setDaemon(true);
        pollThread.start();
        log.info("Execution worker started (poll-interval={}, batch-size={}, sandbox-image={})",
                properties.getPollInterval(), properties.getBatchSize(), properties.getSandboxImage());
    }

    @Override
    public void stop() {
        running = false;
        if (pollThread != null) {
            pollThread.interrupt();
            try {
                pollThread.join(Duration.ofSeconds(5).toMillis());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
        log.info("Execution worker stopped");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /**
     * Startup recovery (D3 step 1): a single worker instance owns the queue
     * (ADR-010 §2), so any row still RUNNING after a restart is reverted to
     * QUEUED with its start time cleared.
     */
    private void startupRecovery() {
        Integer reverted = transactionTemplate.execute(status -> submissionRepository.revertRunningToQueued());
        if (reverted != null && reverted > 0) {
            log.info("Startup recovery: reverted {} RUNNING submission(s) to QUEUED", reverted);
        }
    }

    /**
     * Preflight (D3 step 1): the Docker daemon must answer a ping and the
     * Vault-seeded sandbox image must exist. Any failure throws — the context
     * fails to start and the JVM exits non-zero (loud, not silent: F4a's
     * "exits 0" must never recur).
     */
    private void preflight() {
        String image = properties.getSandboxImage();
        if (image == null || image.isBlank()) {
            throw new IllegalStateException(
                    "Worker preflight failed: leetcode150.execution.sandbox-image is not configured "
                            + "(expected in Vault secret/execution)");
        }
        try {
            dockerClient.pingCmd().exec();
        } catch (RuntimeException ex) {
            throw new IllegalStateException(
                    "Worker preflight failed: Docker daemon unreachable — the worker container must have "
                            + "the Docker socket mounted (see deploy/docker-compose.yml)", ex);
        }
        try {
            dockerClient.inspectImageCmd(image).exec();
        } catch (NotFoundException ex) {
            throw new IllegalStateException(
                    "Worker preflight failed: sandbox image " + image + " is absent — build it first "
                            + "(docker build -t " + image + " sandbox-image/, see RUNBOOK)", ex);
        }
        log.info("Worker preflight OK: Docker daemon reachable, sandbox image {} present", image);
    }

    private void pollLoop() {
        while (running) {
            try {
                processBatch();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                log.info("Worker poll loop interrupted during shutdown — an in-flight row is left for "
                        + "the next startup's recovery pass");
                return;
            } catch (RuntimeException ex) {
                log.error("Worker batch failed", ex);
            }
            try {
                Thread.sleep(properties.getPollInterval().toMillis());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /**
     * Claims one batch of QUEUED rows in a single transaction (FOR UPDATE
     * SKIP LOCKED) and flips them to RUNNING. Rows left unclaimed when
     * shutdown begins are reverted to QUEUED.
     */
    private void processBatch() throws InterruptedException {
        List<Submission> batch = transactionTemplate.execute(status -> {
            List<Submission> claimed = submissionRepository.claimQueued(properties.getBatchSize());
            Instant now = Instant.now();
            for (Submission submission : claimed) {
                submission.setStatus(SubmissionStatus.RUNNING);
                submission.setStartedAt(now);
            }
            submissionRepository.saveAllAndFlush(claimed);
            return claimed;
        });
        if (batch == null || batch.isEmpty()) {
            return;
        }
        for (Submission claimed : batch) {
            if (!running) {
                revertToQueued(claimed.getId());
                continue;
            }
            processOne(claimed);
        }
    }

    private void revertToQueued(UUID submissionId) {
        transactionTemplate.executeWithoutResult(status -> submissionRepository.findById(submissionId)
                .ifPresent(submission -> {
                    submission.setStatus(SubmissionStatus.QUEUED);
                    submission.setStartedAt(null);
                }));
        log.info("Reverted submission {} to QUEUED (shutdown)", submissionId);
    }

    private void processOne(Submission claimed) throws InterruptedException {
        // D3 step 3: MDC correlationId from the stored row (the API always
        // stores one at enqueue; the fallback keeps the worker total).
        String correlationId = claimed.getCorrelationId() != null && !claimed.getCorrelationId().isBlank()
                ? claimed.getCorrelationId()
                : UUID.randomUUID().toString();
        MDC.put(CorrelationIds.MDC_KEY, correlationId);
        try {
            Submission submission = submissionRepository.findById(claimed.getId()).orElse(null);
            if (submission == null) {
                return;
            }
            try {
                judge(submission, correlationId);
            } catch (RuntimeException ex) {
                // Infrastructure failure (daemon error, content fetch failure
                // after retries, unsupported language): FAILED + message, no
                // outbox row (D3 step 3, D6).
                completeFailed(submission, infrastructureMessage(ex));
            }
        } finally {
            MDC.remove(CorrelationIds.MDC_KEY);
        }
    }

    private void judge(Submission submission, String correlationId) throws InterruptedException {
        if (!SUPPORTED_LANGUAGE.equals(submission.getLanguage())) {
            completeFailed(submission, "unsupported language: " + submission.getLanguage());
            return;
        }
        // The worker re-fetches the judging content at judge time (D3): the
        // API's enqueue-time pre-check never replaces this fetch.
        JudgedContent content = judgingClient.fetchJudgingContent(submission.getProblemId());
        List<JudgedTestCase> allCases = content.testCases();
        List<JudgedTestCase> visibleCases = allCases.stream()
                .filter(testCase -> !Boolean.TRUE.equals(testCase.hidden()))
                .toList();
        // RUN mode never requests hidden cases (D6); SUBMIT sends them to the
        // sandbox and the harness runs them only when all visible passed.
        List<JudgedTestCase> hiddenCases = submission.getMode() == SubmissionMode.SUBMIT
                ? allCases.stream().filter(testCase -> Boolean.TRUE.equals(testCase.hidden())).toList()
                : List.of();

        SandboxRequest request = new SandboxRequest(
                submission.getCode(),
                content.entryMethod(),
                toSandboxCases(visibleCases),
                toSandboxCases(hiddenCases),
                submission.getMode());

        SandboxRunResult result = sandboxRunner.run(request);
        VerdictMapper.Judgement judgement = result.phase() == SandboxRunResult.Phase.COMPILE
                ? VerdictMapper.mapCompilePhase(result)
                : VerdictMapper.mapTestPhase(result, visibleCases, objectMapper);
        completeWithVerdict(submission, correlationId, judgement);
    }

    /**
     * Persists COMPLETED + verdict + visible_results + message + completed_at
     * AND inserts the SubmissionCompletedEvent outbox row in the SAME
     * transaction (D3 step 3). The payload carries the stored correlationId —
     * the relay extracts it for MDC on the consumer side.
     */
    private void completeWithVerdict(Submission submission, String correlationId,
            VerdictMapper.Judgement judgement) {
        transactionTemplate.executeWithoutResult(status -> {
            Submission managed = requireSubmission(submission.getId());
            managed.setStatus(SubmissionStatus.COMPLETED);
            managed.setVerdict(judgement.verdict().name());
            managed.setVisibleResults(judgement.visibleResults());
            managed.setMessage(judgement.message());
            managed.setCompletedAt(Instant.now());
            submissionRepository.saveAndFlush(managed);
            outboxEventWriter.write(SubmissionCompletedEvent.of(
                    submission.getId(), submission.getUserId(), submission.getProblemId(),
                    submission.getLanguage(), judgement.verdict().name(), correlationId));
        });
        meterRegistry.counter(SUBMISSIONS_COUNTER,
                "verdict", judgement.verdict().name(),
                "mode", submission.getMode().name()).increment();
        // D3 step 4: one request-scoped INFO line per processed submission.
        log.info("Processed submission {} mode={} status=COMPLETED verdict={}",
                submission.getId(), submission.getMode(), judgement.verdict());
    }

    private void completeFailed(Submission submission, String message) {
        transactionTemplate.executeWithoutResult(status -> {
            Submission managed = requireSubmission(submission.getId());
            managed.setStatus(SubmissionStatus.FAILED);
            managed.setMessage(VerdictMapper.truncate(message));
            managed.setCompletedAt(Instant.now());
            submissionRepository.saveAndFlush(managed);
        });
        // No outbox row for FAILED (D3: infrastructure failures publish
        // nothing); the submissions counter is verdict-tagged, so FAILED rows
        // are not counted there.
        log.info("Processed submission {} mode={} status=FAILED message={}",
                submission.getId(), submission.getMode(), message);
    }

    private Submission requireSubmission(UUID submissionId) {
        return submissionRepository.findById(submissionId)
                .orElseThrow(() -> new IllegalStateException("submission vanished: " + submissionId));
    }

    private static List<SandboxRequest.SandboxTestCase> toSandboxCases(List<JudgedTestCase> cases) {
        return cases.stream()
                .map(testCase -> new SandboxRequest.SandboxTestCase(
                        testCase.id(), testCase.input(), testCase.expectedOutput()))
                .toList();
    }

    private static String infrastructureMessage(Throwable ex) {
        String message = ex.getMessage();
        return (message == null || message.isBlank()) ? ex.getClass().getSimpleName() : message;
    }
}
