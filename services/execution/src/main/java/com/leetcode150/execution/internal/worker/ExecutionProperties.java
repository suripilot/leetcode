package com.leetcode150.execution.internal.worker;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Binding of {@code leetcode150.execution.*} (brief P4, decisions D3/D5). The
 * resource limits and sandbox image come from {@code config-repo/execution.yaml}
 * and Vault ({@code secret/execution}); the poll-loop knobs are additive keys
 * added by this slice. Registered only under the {@code worker} profile — the
 * API side never binds or reads these.
 */
@ConfigurationProperties(prefix = "leetcode150.execution")
public class ExecutionProperties {

    /** Wall-clock limit for the test phase (compile has its own limit). */
    private Duration timeout = Duration.ofSeconds(5);

    /** Container memory limit in MB; memory-swap is set equal (no swap escape). */
    private int maxMemoryMb = 256;

    /** Documentation-only in P4 unless a CPU-time check is added (see P4a reply). */
    private int maxCpuSeconds = 10;

    /** Wall-clock limit for the javac compile phase. */
    private Duration compileTimeout = Duration.ofSeconds(15);

    /** Container pids limit (fork-bomb containment). */
    private long maxPids = 64;

    /** Fixed delay between worker claim batches. */
    private Duration pollInterval = Duration.ofSeconds(1);

    /** Maximum QUEUED rows claimed per batch (FOR UPDATE SKIP LOCKED). */
    private int batchSize = 4;

    /** Sandbox image reference (Vault-seeded secret key). */
    private String sandboxImage;

    public Duration getTimeout() {
        return timeout;
    }

    public void setTimeout(Duration timeout) {
        this.timeout = timeout;
    }

    public int getMaxMemoryMb() {
        return maxMemoryMb;
    }

    public void setMaxMemoryMb(int maxMemoryMb) {
        this.maxMemoryMb = maxMemoryMb;
    }

    public int getMaxCpuSeconds() {
        return maxCpuSeconds;
    }

    public void setMaxCpuSeconds(int maxCpuSeconds) {
        this.maxCpuSeconds = maxCpuSeconds;
    }

    public Duration getCompileTimeout() {
        return compileTimeout;
    }

    public void setCompileTimeout(Duration compileTimeout) {
        this.compileTimeout = compileTimeout;
    }

    public long getMaxPids() {
        return maxPids;
    }

    public void setMaxPids(long maxPids) {
        this.maxPids = maxPids;
    }

    public Duration getPollInterval() {
        return pollInterval;
    }

    public void setPollInterval(Duration pollInterval) {
        this.pollInterval = pollInterval;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public String getSandboxImage() {
        return sandboxImage;
    }

    public void setSandboxImage(String sandboxImage) {
        this.sandboxImage = sandboxImage;
    }
}
