package com.leetcode150.execution.internal.worker;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.command.CreateContainerResponse;
import com.github.dockerjava.api.command.ExecCreateCmdResponse;
import com.github.dockerjava.api.command.InspectExecResponse;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.core.command.ExecStartResultCallback;

import tools.jackson.databind.ObjectMapper;

/**
 * Drives the ephemeral judging sandbox (brief P4, decision D5; ADR-010 §3):
 * one hardened container per run, created from the Vault-seeded sandbox
 * image, files pushed in as base64-encoded exec commands (the same Docker
 * socket every other command travels — no bind mounts, no host paths, no
 * shared volumes), compile → test execs with per-phase wall-clock
 * deadlines, and {@code docker rm -f} in a {@code finally} block
 * (ephemeral, no residue).
 *
 * <p>
 * Transfer design history — both earlier mechanisms are proven dead ends
 * on this stack: exec-stdin ({@code cat > ...}) never receives EOF because
 * docker-java's hijacked transport never shuts the write side; the Docker
 * archive API ({@code docker cp} channel) is rejected by the daemon for
 * every path that is not a volume on a read-only-rootfs container (moby
 * {@code checkIfPathIsInAVolume} — tmpfs does not qualify), and
 * docker-java's PUT reported success although the file never landed in the
 * container (observed on the dev daemon; see the P4a reply). Base64-via-exec
 * sidesteps both: bounded chunks, deterministic, daemon-native, and still
 * entirely socket-bound (ADR-010 §3).
 *
 * <p>
 * The hardening flag set is identical on every platform (Windows Docker
 * Desktop vs Linux deltas must not change the limits — plan Risks):
 * {@code network=none}, non-root user, read-only rootfs with tmpfs only for
 * {@code /work} and {@code /tmp}, {@code cap-drop=ALL},
 * {@code no-new-privileges}, memory = memory-swap (no swap escape),
 * 1.0 CPU, pids limit. Wall-clock: the test phase is killed at
 * {@code leetcode150.execution.timeout} and the compile phase at
 * {@code leetcode150.execution.compile-timeout} (a compile that hangs is a
 * timeout, not an infrastructure failure). File transfer runs bounded
 * execs under {@code TRANSFER_BUDGET}; a failure there is infrastructure
 * (FAILED, never a verdict).
 *
 * <p>
 * Worker-profile only: the API container never sees the Docker socket
 * (decision D8) and never constructs this bean.
 */
@Profile("worker")
@Component
public class SandboxRunner {

    private static final Logger log = LoggerFactory.getLogger(SandboxRunner.class);

    static final String WORK_DIR = "/work";
    static final String SANDBOX_USER = "10001:10001";
    // mode=1777 is REQUIRED, not cosmetic: a Docker tmpfs mount whose target
    // already exists in the image inherits that directory's mode (verified
    // empirically — /work baked 0755 into the image came back root-owned
    // 0755 on the tmpfs root, blocking the sandbox user; /tmp's 1777 in the
    // alpine base was writable). Explicit mode keeps the limit identical on
    // every platform regardless of what the image baked in.
    private static final String WORK_TMPFS = "rw,size=64m,mode=1777";
    private static final String TMP_TMPFS = "rw,size=16m,mode=1777";
    private static final long ONE_CPU_NANOS = 1_000_000_000L;
    // Transfer budget: the transfer scripts are worker-generated content on
    // tmpfs (printf | base64 -d) — milliseconds in practice; the budget only
    // catches a stalled daemon stream (infrastructure, never a verdict,
    // ADR-010 §6).
    private static final Duration TRANSFER_BUDGET = Duration.ofSeconds(30);
    // Chunk size in base64 characters: a multiple of 4 so every chunk
    // decodes independently ({@code base64 -d} per chunk), and small enough
    // to keep each {@code sh -c} argument far below the Linux per-argument
    // limit (MAX_ARG_STRLEN = 128 KiB) — the largest admissible payload is
    // 65536 code characters (≤ 3 UTF-8 bytes each) ≈ 256 KiB of base64 ≈ 4
    // chunks.
    private static final int TRANSFER_CHUNK_CHARS = 65_536;

    private final DockerClient dockerClient;
    private final ExecutionProperties properties;
    private final ObjectMapper objectMapper;

    public SandboxRunner(DockerClient dockerClient, ExecutionProperties properties, ObjectMapper objectMapper) {
        this.dockerClient = dockerClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    /**
     * Runs one full judging pipeline (transfer → compile → test) in a fresh
     * hardened container. Returns the phase-tagged outcome; transfer
     * failures throw {@link SandboxInfrastructureException} (infrastructure,
     * never a verdict). Interrupts (worker shutdown) propagate so the caller
     * can revert the row to QUEUED.
     */
    public SandboxRunResult run(SandboxRequest request) throws InterruptedException {
        String containerId = null;
        try {
            containerId = createContainer();
            transferFiles(containerId, request);

            SandboxRunResult compile = execWithDeadline(containerId,
                    List.of("sh", "-c", "mkdir -p " + WORK_DIR + "/classes && javac -parameters -d "
                            + WORK_DIR + "/classes " + WORK_DIR + "/Solution.java"),
                    properties.getCompileTimeout(), SandboxRunResult.Phase.COMPILE);
            if (compile.exitCode() != 0 || compile.wallClockExceeded()) {
                return compile; // COMPILE_ERROR / TIME_LIMIT_EXCEEDED — mapped by the caller
            }

            List<String> testCommand = testCommand(request);
            return execWithDeadline(containerId, testCommand, properties.getTimeout(),
                    SandboxRunResult.Phase.TEST);
        } finally {
            if (containerId != null) {
                removeContainer(containerId);
            }
        }
    }

    private String createContainer() {
        HostConfig hostConfig = buildHostConfig(properties);
        CreateContainerResponse created = dockerClient
                .createContainerCmd(properties.getSandboxImage())
                .withUser(SANDBOX_USER)
                .withCmd("tail", "-f", "/dev/null")
                .withReadonlyRootfs(true)
                .withHostConfig(hostConfig)
                .exec();
        dockerClient.startContainerCmd(created.getId()).exec();
        log.debug("Created sandbox container {} from image {}", created.getId(), properties.getSandboxImage());
        return created.getId();
    }

    /**
     * The hardening flag set (brief P4, decision D5; ADR-010 §3) — extracted
     * as a package-private static so the unit suite can assert every flag
     * without a Docker daemon. Identical on every platform: network=none,
     * cap-drop=ALL, no-new-privileges, memory=memory-swap (no swap escape),
     * 1.0 CPU, pids limit, tmpfs-only writable paths.
     */
    static HostConfig buildHostConfig(ExecutionProperties properties) {
        long memoryBytes = (long) properties.getMaxMemoryMb() * 1024L * 1024L;
        return HostConfig.newHostConfig()
                .withNetworkMode("none")
                .withCapDrop(Capability.ALL)
                .withSecurityOpts(List.of("no-new-privileges"))
                .withMemory(memoryBytes)
                .withMemorySwap(memoryBytes)
                .withNanoCPUs(ONE_CPU_NANOS)
                .withPidsLimit(properties.getMaxPids())
                .withTmpFs(Map.of(WORK_DIR, WORK_TMPFS, "/tmp", TMP_TMPFS));
    }

    /**
     * Pushes the user code and the tests files into the container as
     * base64-encoded exec commands (ADR-010 §3: no bind mounts, no host
     * paths, no shared volumes — every byte travels over the same Docker
     * socket as every other command). RUN mode writes only the visible
     * tests file (D6: RUN never requests hidden cases). The execs run as
     * the sandbox user ({@value #SANDBOX_USER}), so the materialised files
     * are owned by it.
     */
    private void transferFiles(String containerId, SandboxRequest request) throws InterruptedException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("Solution.java", request.code().getBytes(StandardCharsets.UTF_8));
        files.put("tests-visible.json", testsFileJson(request.entryMethod(), request.visibleCases()));
        if (request.submitMode()) {
            files.put("tests-hidden.json", testsFileJson(request.entryMethod(), request.hiddenCases()));
        }
        try {
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                execTransfer(containerId, transferScripts(file.getKey(), file.getValue()));
            }
        } catch (SandboxInfrastructureException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new SandboxInfrastructureException(
                    "sandbox file transfer failed (exec transfer into " + WORK_DIR + ")", ex);
        }
        log.debug("Transferred {} file(s) into sandbox container {}", files.size(), containerId);
    }

    /**
     * Builds the {@code sh -c} scripts that materialise one file under
     * {@value #WORK_DIR}: the content is base64-encoded worker-side and
     * decoded inside the container. Chunks are 4-character aligned so each
     * {@code base64 -d} invocation decodes independently; the first chunk
     * creates/truncates the target, the rest append. The base64 alphabet
     * contains no single quote, so the chunk is safe inside {@code '...'}.
     * Package-private for unit testing.
     */
    static List<String> transferScripts(String fileName, byte[] content) {
        if (!fileName.matches("[A-Za-z0-9._-]+")) {
            throw new IllegalArgumentException("unsafe sandbox file name: " + fileName);
        }
        String encoded = Base64.getEncoder().encodeToString(content);
        List<String> scripts = new ArrayList<>();
        if (encoded.isEmpty()) {
            // Empty file: one exec still materialises it (base64 -d on empty
            // input produces an empty file).
            scripts.add(transferScript(fileName, "", false));
            return scripts;
        }
        for (int offset = 0; offset < encoded.length(); offset += TRANSFER_CHUNK_CHARS) {
            int end = Math.min(offset + TRANSFER_CHUNK_CHARS, encoded.length());
            scripts.add(transferScript(fileName, encoded.substring(offset, end), offset > 0));
        }
        return scripts;
    }

    private static String transferScript(String fileName, String chunk, boolean append) {
        return "printf %s '" + chunk + "' | base64 -d " + (append ? ">>" : ">") + " " + WORK_DIR + "/"
                + fileName;
    }

    /**
     * Runs the transfer scripts of one file to completion, each bounded by
     * {@code TRANSFER_BUDGET}; any failure — stream error, budget expiry,
     * non-zero exit — is infrastructure ({@link SandboxInfrastructureException}),
     * never a verdict (ADR-010 §6). A failed script's stderr is
     * decoder/plumbing output only — it never echoes submission content.
     */
    private void execTransfer(String containerId, List<String> scripts) throws InterruptedException {
        for (String script : scripts) {
            ExecCreateCmdResponse exec = dockerClient.execCreateCmd(containerId)
                    .withCmd("sh", "-c", script)
                    .withWorkingDir(WORK_DIR)
                    .withUser(SANDBOX_USER)
                    .withAttachStdin(false)
                    .withAttachStdout(true)
                    .withAttachStderr(true)
                    .exec();

            ByteArrayOutputStream stdout = new ByteArrayOutputStream();
            ByteArrayOutputStream stderr = new ByteArrayOutputStream();
            ExecStartResultCallback callback = new ExecStartResultCallback(stdout, stderr);
            dockerClient.execStartCmd(exec.getId()).exec(callback);

            long deadlineNanos = System.nanoTime() + TRANSFER_BUDGET.toNanos();
            boolean streamClosed;
            try {
                streamClosed = callback.awaitCompletion(
                        Math.max(0L, deadlineNanos - System.nanoTime()), TimeUnit.NANOSECONDS);
            } catch (RuntimeException ex) {
                throw new SandboxInfrastructureException(
                        "sandbox transfer exec stream failed for container " + containerId, ex);
            }
            if (!streamClosed) {
                throw new SandboxInfrastructureException("sandbox transfer exceeded its "
                        + TRANSFER_BUDGET + " budget (container " + containerId + ")");
            }
            int exitCode = awaitExitCode(exec.getId());
            if (exitCode != 0) {
                throw new SandboxInfrastructureException("sandbox transfer command failed with exit code "
                        + exitCode + " (stderr: " + stderr.toString(StandardCharsets.UTF_8).trim() + ")");
            }
        }
    }

    private byte[] testsFileJson(String entryMethod, List<SandboxRequest.SandboxTestCase> cases) {
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("entryMethod", entryMethod);
        file.put("cases", cases.stream().map(testCase -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", testCase.id());
            row.put("input", testCase.input());
            row.put("expectedOutput", testCase.expectedOutput());
            return row;
        }).toList());
        try {
            return objectMapper.writeValueAsBytes(file);
        } catch (RuntimeException ex) {
            throw new SandboxInfrastructureException("failed to serialize the sandbox tests file", ex);
        }
    }

    private List<String> testCommand(SandboxRequest request) {
        // The lib/* wildcard MUST stay quoted: sh would otherwise expand it
        // into space-separated arguments before java sees the classpath.
        StringBuilder command = new StringBuilder("java -cp \"")
                .append(WORK_DIR).append("/classes:/opt/runner/classes:/opt/runner/lib/*\" TestHarness ")
                .append(WORK_DIR).append("/tests-visible.json");
        if (request.submitMode()) {
            command.append(' ').append(WORK_DIR).append("/tests-hidden.json");
        }
        return List.of("sh", "-c", command.toString());
    }

    /**
     * Creates one exec, starts it, and waits for the output stream to close
     * with a wall-clock deadline: on expiry the whole container is killed
     * (the exec process dies with it — there is no per-exec kill in the
     * Docker API) and the result is flagged {@code wallClockExceeded}.
     * stdout/stderr are demultiplexed by docker-java's frame callback; the
     * completion latch fires only after the last frame arrived, so reading
     * the buffers afterwards is race-free. The exit code is read via exec
     * inspect once the process is known to have exited.
     */
    private SandboxRunResult execWithDeadline(String containerId, List<String> command, Duration budget,
            SandboxRunResult.Phase phase) throws InterruptedException {
        ExecCreateCmdResponse exec = dockerClient.execCreateCmd(containerId)
                .withCmd(command.toArray(String[]::new))
                .withWorkingDir(WORK_DIR)
                .withUser(SANDBOX_USER)
                .withAttachStdin(false)
                .withAttachStdout(true)
                .withAttachStderr(true)
                .exec();

        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        ExecStartResultCallback callback = new ExecStartResultCallback(stdout, stderr);
        dockerClient.execStartCmd(exec.getId()).exec(callback);

        long deadlineNanos = System.nanoTime() + budget.toNanos();
        while (true) {
            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0) {
                log.warn("Sandbox {} phase {} exceeded its {} wall-clock budget — killing container {}",
                        containerId, phase, budget, containerId);
                killContainerQuietly(containerId);
                return SandboxRunResult.killed(phase,
                        stdout.toString(StandardCharsets.UTF_8), stderr.toString(StandardCharsets.UTF_8));
            }
            boolean streamClosed;
            try {
                streamClosed = callback.awaitCompletion(remainingNanos, TimeUnit.NANOSECONDS);
            } catch (RuntimeException ex) {
                // Daemon-side stream failure (transport error, container died
                // unexpectedly): infrastructure, never a verdict (ADR-010 §6).
                throw new SandboxInfrastructureException(
                        "sandbox exec stream failed for container " + containerId, ex);
            }
            if (streamClosed) {
                return SandboxRunResult.completed(phase, awaitExitCode(exec.getId()),
                        stdout.toString(StandardCharsets.UTF_8), stderr.toString(StandardCharsets.UTF_8));
            }
            // awaitCompletion timed out without the deadline passing: loop.
        }
    }

    /**
     * Reads the exec exit code once the process is known to have exited
     * (bounded retry: the stream close and the exec state flip are separate
     * daemon events). A null/missing code means the exec was destroyed —
     * reported as -1.
     */
    private int awaitExitCode(String execId) {
        for (int attempt = 0; attempt < 10; attempt++) {
            InspectExecResponse inspect = dockerClient.inspectExecCmd(execId).exec();
            if (!Boolean.TRUE.equals(inspect.isRunning())) {
                return inspect.getExitCode() == null ? -1 : inspect.getExitCode();
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return -1;
            }
        }
        log.warn("Exec {} never settled after its stream closed — reporting exit code -1", execId);
        return -1;
    }

    private void killContainerQuietly(String containerId) {
        try {
            dockerClient.killContainerCmd(containerId).exec();
        } catch (RuntimeException ex) {
            log.warn("Failed to kill sandbox container {}: {}", containerId, ex.getMessage());
        }
    }

    private void removeContainer(String containerId) {
        try {
            dockerClient.removeContainerCmd(containerId).withForce(true).exec();
            log.debug("Removed sandbox container {}", containerId);
        } catch (RuntimeException ex) {
            log.warn("Failed to remove sandbox container {}: {}", containerId, ex.getMessage());
        }
    }
}
