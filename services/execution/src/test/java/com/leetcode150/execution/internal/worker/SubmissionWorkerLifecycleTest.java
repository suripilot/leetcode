package com.leetcode150.execution.internal.worker;

import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.command.InspectImageCmd;
import com.github.dockerjava.api.command.PingCmd;
import com.leetcode150.common.events.OutboxEventWriter;
import com.leetcode150.execution.internal.LearningJudgingClient;
import com.leetcode150.execution.internal.SubmissionRepository;

import io.micrometer.core.instrument.MeterRegistry;

import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Regression for F16 (revision 4): the worker runs under
 * {@code --spring.main.web-application-type=none}, so the poll thread must be
 * non-daemon or the JVM exits 0 immediately after {@code main} returns.
 */
class SubmissionWorkerLifecycleTest {

    private SubmissionWorker worker;

    @AfterEach
    void tearDown() {
        if (worker != null) {
            worker.stop();
        }
    }

    @Test
    void startLeavesThePollThreadNonDaemonAndStopTerminatesIt() throws Exception {
        SubmissionRepository repository = mock(SubmissionRepository.class);
        when(repository.revertRunningToQueued()).thenReturn(0);
        DockerClient dockerClient = mock(DockerClient.class);
        when(dockerClient.pingCmd()).thenReturn(mock(PingCmd.class));
        when(dockerClient.inspectImageCmd(any())).thenReturn(mock(InspectImageCmd.class));
        ExecutionProperties properties = new ExecutionProperties();
        properties.setSandboxImage("leetcode150/execution-sandbox:latest");
        properties.setPollInterval(Duration.ofMillis(50));

        PlatformTransactionManager txManager = new PlatformTransactionManager() {
            @Override
            public org.springframework.transaction.TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(org.springframework.transaction.TransactionStatus status) {
            }

            @Override
            public void rollback(org.springframework.transaction.TransactionStatus status) {
            }
        };
        worker = new SubmissionWorker(repository, mock(SandboxRunner.class), mock(LearningJudgingClient.class),
                mock(OutboxEventWriter.class), properties, dockerClient, mock(MeterRegistry.class),
                JsonMapper.builder().build(), txManager);

        worker.start();
        Thread pollThread = Thread.getAllStackTraces().keySet().stream()
                .filter(t -> "execution-worker-poll".equals(t.getName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("poll thread not started"));
        assertFalse(pollThread.isDaemon(), "poll thread must be non-daemon to keep the worker JVM alive");
        assertTrue(pollThread.isAlive());

        worker.stop();
        pollThread.join(2000);
        assertFalse(pollThread.isAlive(), "stop() must terminate the poll thread");
    }
}
