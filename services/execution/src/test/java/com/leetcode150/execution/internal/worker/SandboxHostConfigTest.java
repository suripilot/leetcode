package com.leetcode150.execution.internal.worker;

import java.util.Arrays;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.HostConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit suite for the sandbox hardening flag set (brief P4, decision D5;
 * ADR-010 §3): asserts every containment flag {@link SandboxRunner} applies
 * at container creation — no Docker daemon required. The literals are
 * deliberate: they pin the contract, not the implementation constants.
 */
class SandboxHostConfigTest {

    private static ExecutionProperties defaultProperties() {
        ExecutionProperties properties = new ExecutionProperties();
        properties.setMaxMemoryMb(256);
        properties.setMaxPids(64);
        return properties;
    }

    @Test
    void networkIsFullyDisabled() {
        HostConfig hostConfig = SandboxRunner.buildHostConfig(defaultProperties());
        assertEquals("none", hostConfig.getNetworkMode());
    }

    @Test
    void allCapabilitiesAreDropped() {
        HostConfig hostConfig = SandboxRunner.buildHostConfig(defaultProperties());
        assertTrue(Arrays.asList(hostConfig.getCapDrop()).contains(Capability.ALL),
                "cap-drop must include ALL");
    }

    @Test
    void noNewPrivilegesIsSet() {
        HostConfig hostConfig = SandboxRunner.buildHostConfig(defaultProperties());
        assertTrue(hostConfig.getSecurityOpts().contains("no-new-privileges"));
    }

    @Test
    void memoryAndSwapAreCappedIdenticallySoThereIsNoSwapEscape() {
        HostConfig hostConfig = SandboxRunner.buildHostConfig(defaultProperties());
        long expected = 256L * 1024L * 1024L;
        assertEquals(expected, hostConfig.getMemory());
        assertEquals(expected, hostConfig.getMemorySwap(),
                "memory-swap must equal the memory limit (no swap escape)");
    }

    @Test
    void memoryFollowsTheConfiguredLimit() {
        ExecutionProperties properties = defaultProperties();
        properties.setMaxMemoryMb(128);
        HostConfig hostConfig = SandboxRunner.buildHostConfig(properties);
        assertEquals(128L * 1024L * 1024L, hostConfig.getMemory());
    }

    @Test
    void exactlyOneCpuIsGranted() {
        HostConfig hostConfig = SandboxRunner.buildHostConfig(defaultProperties());
        assertEquals(1_000_000_000L, hostConfig.getNanoCPUs());
    }

    @Test
    void pidsLimitFollowsTheConfiguredValue() {
        ExecutionProperties properties = defaultProperties();
        properties.setMaxPids(32);
        HostConfig hostConfig = SandboxRunner.buildHostConfig(properties);
        assertEquals(32L, hostConfig.getPidsLimit());
    }

    @Test
    void onlyTmpfsPathsAreWritableAndTheyAreWorldWritableSticky() {
        HostConfig hostConfig = SandboxRunner.buildHostConfig(defaultProperties());
        Map<String, String> tmpFs = hostConfig.getTmpFs();
        assertEquals(2, tmpFs.size());
        // mode=1777 is load-bearing: tmpfs roots inherit the image dir mode
        // otherwise (found empirically — the baked /work dir is root-owned
        // 0755 and the untrusted uid 10001 could not write into it).
        assertEquals("rw,size=64m,mode=1777", tmpFs.get("/work"));
        assertEquals("rw,size=16m,mode=1777", tmpFs.get("/tmp"));
    }
}
