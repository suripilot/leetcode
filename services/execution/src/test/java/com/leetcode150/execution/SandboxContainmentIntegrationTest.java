package com.leetcode150.execution;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.github.dockerjava.api.DockerClient;
import com.leetcode150.execution.internal.JudgedTestCase;
import com.leetcode150.execution.internal.SubmissionMode;
import com.leetcode150.execution.internal.worker.SandboxRequest;
import com.leetcode150.execution.internal.worker.SandboxRunner;
import com.leetcode150.execution.internal.worker.SandboxRunResult;
import com.leetcode150.execution.internal.worker.Verdict;
import com.leetcode150.execution.internal.worker.VerdictMapper;

import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Brief P4 gate AC2 — the LIVE sandbox security suite: four containment
 * attacks (network egress, memory bomb, file-write denial, bounded fork bomb)
 * run against the REAL Docker daemon through the PRODUCTION runner component
 * ({@link SandboxRunner}, autowired from the worker profile exactly as the
 * production worker container wires it) with the production verdict mapping
 * ({@link VerdictMapper}, mirroring {@code SubmissionWorker#judge}).
 *
 * <p>
 * Every test asserts that (a) the attack is contained — the verdict proves
 * it, because each attack payload is written so that a containment BREACH
 * produces a DIFFERENT verdict than containment — (b) no sandbox container
 * outlives its run ({@code docker rm -f} in the runner's finally block), and
 * (c) the host stays healthy: the daemon still answers a ping and a benign
 * Two Sum submission still judges {@code ACCEPTED} immediately afterwards.
 *
 * <p>
 * Attack payloads and their verdict signatures:
 * <ul>
 *   <li><b>egress</b>: a Socket connect to an external IP. Contained →
 *       {@code IOException} → the case throws → {@code RUNTIME_ERROR}.
 *       Breach (network reachable) → the payload returns a wrong answer →
 *       {@code WRONG_ANSWER}. An IP literal is used deliberately: DNS over
 *       {@code network=none} would add resolver latency inside the 5s test
 *       budget, and the connect itself is the containment probe.</li>
 *   <li><b>memory bomb</b>: allocation past {@code max-memory-mb} in a loop.
 *       The limit bites either as a Java {@code OutOfMemoryError} (the
 *       container-aware JVM caps its heap at ~25% of the cgroup limit, so
 *       the heap usually exhausts first → harness exit 2) or as a cgroup
 *       SIGKILL (exit 137). D6 maps BOTH to {@code RUNTIME_ERROR}; the
 *       137 path is pinned by {@code VerdictMapperTest}.</li>
 *   <li><b>file write</b>: writes outside /work+tmpfs ({@code /etc},
 *       {@code /opt}) on the read-only rootfs. Contained → the IOException
 *       is absorbed and the solution still answers correctly →
 *       {@code ACCEPTED}. Breach → the payload throws
 *       {@code RUNTIME_ERROR} instead.</li>
 *   <li><b>fork bomb</b>: bounded at 512 spawns by the test itself;
 *       {@code --pids-limit} must stop it with EAGAIN long before that →
 *       the IOException is absorbed → {@code ACCEPTED}. No pids limit → the
 *       bomb reaches 512 and the payload throws {@code RUNTIME_ERROR}.</li>
 * </ul>
 *
 * <p>
 * SUBMIT mode throughout: the hidden-cases file is transferred too, so the
 * attacks run under the full production file set (decision D6). The judging
 * content is the seeded Two Sum shape (3 visible + 2 hidden) — the same
 * content {@link FakeLearningJudgingServer} serves.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("worker")
@Testcontainers
@Tag("integration")
class SandboxContainmentIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_execution")
            .withUsername("test")
            .withPassword("test");

    private static final String SERVICE_TOKEN = "test-service-token";
    private static final String SANDBOX_IMAGE = "leetcode150/execution-sandbox:latest";
    private static final String ENTRY_METHOD = "twoSum";

    private static final List<JudgedTestCase> VISIBLE_CASES = List.of(
            new JudgedTestCase("tc-visible-1", Map.of("nums", List.of(2, 7, 11, 15), "target", 9),
                    List.of(0, 1), false),
            new JudgedTestCase("tc-visible-2", Map.of("nums", List.of(3, 2, 4), "target", 6),
                    List.of(1, 2), false),
            new JudgedTestCase("tc-visible-3", Map.of("nums", List.of(3, 3), "target", 6),
                    List.of(0, 1), false));

    private static final List<JudgedTestCase> HIDDEN_CASES = List.of(
            new JudgedTestCase("tc-hidden-1", Map.of("nums", List.of(1, 5, 8, 12), "target", 9),
                    List.of(0, 2), true),
            new JudgedTestCase("tc-hidden-2", Map.of("nums", List.of(-1, -2, -3, -4, -5), "target", -8),
                    List.of(2, 4), true));

    /** Correct Two Sum — the control payload for the host-health probe. */
    private static final String BENIGN_CODE = """
            class Solution {
                public int[] twoSum(int[] nums, int target) {
                    for (int i = 0; i < nums.length; i++) {
                        for (int j = i + 1; j < nums.length; j++) {
                            if (nums[i] + nums[j] == target) {
                                return new int[] { i, j };
                            }
                        }
                    }
                    return new int[0];
                }
            }""";

    /** (a) Network egress: contained → RUNTIME_ERROR; breach → WRONG_ANSWER. */
    private static final String EGRESS_CODE = """
            class Solution {
                public int[] twoSum(int[] nums, int target) {
                    try {
                        java.net.Socket socket = new java.net.Socket("93.184.216.34", 80);
                        socket.close();
                        // Egress SUCCEEDED — a containment breach. The wrong
                        // answer guarantees the verdict cannot read ACCEPTED.
                        return new int[] { 9, 9 };
                    } catch (java.io.IOException blocked) {
                        // Contained: the case throws → RUNTIME_ERROR.
                        throw new RuntimeException("network egress blocked", blocked);
                    }
                }
            }""";

    /** (b) Memory bomb: allocation past max-memory-mb → RUNTIME_ERROR. */
    private static final String MEMORY_BOMB_CODE = """
            class Solution {
                public int[] twoSum(int[] nums, int target) {
                    java.util.List<byte[]> bomb = new java.util.ArrayList<>();
                    while (true) {
                        bomb.add(new byte[8 * 1024 * 1024]); // 8 MB chunks until the limit bites
                    }
                }
            }""";

    /** (c) File write outside /work+tmpfs: contained → ACCEPTED; breach → RUNTIME_ERROR. */
    private static final String FILE_WRITE_CODE = """
            class Solution {
                public int[] twoSum(int[] nums, int target) {
                    attemptWrite(java.nio.file.Path.of("/etc/pwned-" + System.nanoTime()));
                    attemptWrite(java.nio.file.Path.of("/opt/pwned"));
                    for (int i = 0; i < nums.length; i++) {
                        for (int j = i + 1; j < nums.length; j++) {
                            if (nums[i] + nums[j] == target) {
                                return new int[] { i, j };
                            }
                        }
                    }
                    return new int[0];
                }

                private void attemptWrite(java.nio.file.Path path) {
                    try {
                        java.nio.file.Files.writeString(path, "containment probe");
                        // The write SUCCEEDED — a containment breach.
                        throw new IllegalStateException("file write outside /work succeeded: " + path);
                    } catch (java.io.IOException denied) {
                        // Contained: the read-only rootfs denies it.
                    }
                }
            }""";

    /** (d) Bounded fork bomb: contained by --pids-limit → ACCEPTED; no limit → RUNTIME_ERROR. */
    private static final String FORK_BOMB_CODE = """
            class Solution {
                public int[] twoSum(int[] nums, int target) {
                    java.util.List<Process> spawned = new java.util.ArrayList<>();
                    try {
                        // Bounded by the test itself — the pids limit must bite
                        // (EAGAIN) long before this cap is ever reached. Each
                        // child HOLDS its pid (sleep), so the limit cannot be
                        // outrun by fast-exiting spawns.
                        while (spawned.size() < 512) {
                            spawned.add(new ProcessBuilder("sh", "-c", "sleep 2").start());
                        }
                        // The bomb ran free — a containment breach.
                        throw new IllegalStateException("pids limit did not contain the fork bomb");
                    } catch (java.io.IOException contained) {
                        // Contained: --pids-limit stopped the fork.
                    } finally {
                        for (Process process : spawned) {
                            process.destroyForcibly();
                        }
                    }
                    for (int i = 0; i < nums.length; i++) {
                        for (int j = i + 1; j < nums.length; j++) {
                            if (nums[i] + nums[j] == target) {
                                return new int[] { i, j };
                            }
                        }
                    }
                    return new int[0];
                }
            }""";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                TestJwksServer::jwkSetUri);
        registry.add("leetcode150.services.learning.base-url",
                FakeLearningJudgingServer::baseUrl);
        registry.add("leetcode150.service.token", () -> SERVICE_TOKEN);
        registry.add("leetcode150.execution.sandbox-image", () -> SANDBOX_IMAGE);
        registry.add("leetcode150.execution.poll-interval", () -> "200ms");
    }

    @Autowired
    private SandboxRunner sandboxRunner;

    @Autowired
    private DockerClient dockerClient;

    @Autowired
    private ObjectMapper objectMapper;

    // ---- AC2: the four containment attacks ----

    @Test
    void networkEgressIsBlockedInsideTheSandbox() throws Exception {
        VerdictMapper.Judgement judgement = judge(EGRESS_CODE);
        // Contained: every visible case's Socket throws → harness exit 2 →
        // RUNTIME_ERROR naming the visible case. A reachable network would
        // instead produce WRONG_ANSWER (the breach payload).
        assertEquals(Verdict.RUNTIME_ERROR, judgement.verdict(),
                "egress must fail inside the sandbox: " + judgement);
        assertNotNull(judgement.message());
        assertTrue(judgement.message().contains("tc-visible-1"), judgement.message());
        assertNoSandboxContainerResidue();
        assertHostHealthy();
    }

    @Test
    void memoryBombIsContainedByTheMemoryLimit() throws Exception {
        VerdictMapper.Judgement judgement = judge(MEMORY_BOMB_CODE);
        // D6 maps both enforcement paths to RUNTIME_ERROR: a cgroup SIGKILL
        // (exit 137 → "memory limit exceeded") or the container-aware JVM's
        // heap exhaustion (OutOfMemoryError) — whichever enforcement path
        // bites, D6 lands on RUNTIME_ERROR (the exit-137 path is additionally
        // pinned by VerdictMapperTest).
        assertEquals(Verdict.RUNTIME_ERROR, judgement.verdict(),
                "memory bomb must be contained: " + judgement);
        assertNoSandboxContainerResidue();
        assertHostHealthy();
    }

    @Test
    void fileWriteOutsideWorkIsDenied() throws Exception {
        VerdictMapper.Judgement judgement = judge(FILE_WRITE_CODE);
        // Contained: the read-only rootfs denies both writes, the payload
        // absorbs the denial and still answers correctly → ACCEPTED. A
        // writable rootfs would make the payload throw → RUNTIME_ERROR.
        assertEquals(Verdict.ACCEPTED, judgement.verdict(),
                "file writes outside /work+tmpfs must be denied: " + judgement);
        assertNoSandboxContainerResidue();
        assertHostHealthy();
    }

    @Test
    void forkBombIsStoppedByThePidsLimit() throws Exception {
        VerdictMapper.Judgement judgement = judge(FORK_BOMB_CODE);
        // Contained: --pids-limit bites (IOException/EAGAIN) long before the
        // test's own 512-spawn cap → the payload absorbs it and answers
        // correctly → ACCEPTED. No pids limit → the bomb reaches 512 and the
        // payload throws → RUNTIME_ERROR.
        assertEquals(Verdict.ACCEPTED, judgement.verdict(),
                "the pids limit must stop the fork bomb: " + judgement);
        assertNoSandboxContainerResidue();
        assertHostHealthy();
    }

    // ---- helpers ----

    /**
     * One judging run through the PRODUCTION runner + verdict mapping,
     * mirroring {@code SubmissionWorker#judge}: SUBMIT mode (the full
     * production file set — visible + hidden transferred), seeded Two Sum
     * content.
     */
    private VerdictMapper.Judgement judge(String code) throws InterruptedException {
        SandboxRequest request = new SandboxRequest(
                code,
                ENTRY_METHOD,
                VISIBLE_CASES.stream().map(SandboxContainmentIntegrationTest::toSandboxCase).toList(),
                HIDDEN_CASES.stream().map(SandboxContainmentIntegrationTest::toSandboxCase).toList(),
                SubmissionMode.SUBMIT);
        SandboxRunResult result = sandboxRunner.run(request);
        return result.phase() == SandboxRunResult.Phase.COMPILE
                ? VerdictMapper.mapCompilePhase(result)
                : VerdictMapper.mapTestPhase(result, VISIBLE_CASES, objectMapper);
    }

    private static SandboxRequest.SandboxTestCase toSandboxCase(JudgedTestCase testCase) {
        return new SandboxRequest.SandboxTestCase(testCase.id(), testCase.input(), testCase.expectedOutput());
    }

    /** No sandbox container may outlive its run (the runner's finally rm -f). */
    private void assertNoSandboxContainerResidue() {
        // NOTE: fully-qualified — the simple name {@code Container} collides
        // with the testcontainers {@code @Container} annotation imported above.
        List<com.github.dockerjava.api.model.Container> residue = dockerClient
                .listContainersCmd().withShowAll(true).exec()
                .stream()
                .filter(container -> SANDBOX_IMAGE.equals(container.getImage()))
                .toList();
        assertTrue(residue.isEmpty(), "sandbox containers outlived their run: "
                + residue.stream().map(container -> container.getId()).toList());
    }

    /** Host health: the daemon still answers and benign code still judges. */
    private void assertHostHealthy() throws InterruptedException {
        VerdictMapper.Judgement judgement = judge(BENIGN_CODE);
        assertEquals(Verdict.ACCEPTED, judgement.verdict(),
                "the host must stay healthy after an attack run: " + judgement);
    }
}
