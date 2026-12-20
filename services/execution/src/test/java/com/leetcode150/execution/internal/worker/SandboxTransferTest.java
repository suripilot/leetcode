package com.leetcode150.execution.internal.worker;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit suite for the sandbox file-transfer encoding
 * ({@link SandboxRunner#transferScripts}): base64 chunking, 4-character
 * alignment, redirect sequencing, quoting safety, and round-trip fidelity
 * for ASCII, multi-byte UTF-8 and empty content. Pure function — no daemon
 * needed.
 */
class SandboxTransferTest {

    @Test
    void smallFileIsASingleChunkThatRoundTrips() {
        byte[] content = "class Solution { public int[] twoSum(int[] n, int t) { return n; } }"
                .getBytes(StandardCharsets.UTF_8);

        List<String> scripts = SandboxRunner.transferScripts("Solution.java", content);

        assertEquals(1, scripts.size());
        String expected = Base64.getEncoder().encodeToString(content);
        assertEquals("printf %s '" + expected + "' | base64 -d > /work/Solution.java", scripts.get(0));
        assertArrayEquals(content, Base64.getDecoder().decode(chunkOf(scripts.get(0))));
    }

    @Test
    void largeFileChunksAreFourAlignedAndConcatenateToTheOriginal() {
        byte[] content = new byte[200_000];
        for (int i = 0; i < content.length; i++) {
            content[i] = (byte) (i % 251); // deterministic, exercises every byte value
        }
        String encoded = Base64.getEncoder().encodeToString(content);

        List<String> scripts = SandboxRunner.transferScripts("tests-visible.json", content);

        int expectedChunks = (encoded.length() + 65_535) / 65_536;
        assertEquals(expectedChunks, scripts.size());
        StringBuilder rejoined = new StringBuilder();
        for (int i = 0; i < scripts.size(); i++) {
            String chunk = chunkOf(scripts.get(i));
            assertEquals(0, chunk.length() % 4, "every chunk must be 4-aligned for independent decoding");
            assertTrue(chunk.matches("[A-Za-z0-9+/=]+"), "chunks must stay inside the base64 alphabet");
            if (i < scripts.size() - 1) {
                assertEquals(65_536, chunk.length());
            }
            // Redirect sequencing: the first chunk creates, the rest append.
            assertTrue(scripts.get(i).contains(i == 0 ? " | base64 -d > /work/tests-visible.json"
                    : " | base64 -d >> /work/tests-visible.json"));
            rejoined.append(chunk);
        }
        assertEquals(encoded, rejoined.toString());
        assertArrayEquals(content, Base64.getDecoder().decode(rejoined.toString()));
    }

    @Test
    void firstChunkTruncatesAndTheRestAppend() {
        // 60000 bytes -> 80000 base64 chars -> chunks of 65536 + 14464.
        byte[] content = new byte[60_000];

        List<String> scripts = SandboxRunner.transferScripts("Solution.java", content);

        assertEquals(2, scripts.size());
        assertTrue(scripts.get(0).contains(" | base64 -d > /work/Solution.java"));
        assertTrue(scripts.get(1).contains(" | base64 -d >> /work/Solution.java"));
    }

    @Test
    void emptyContentStillMaterialisesAnEmptyFile() {
        List<String> scripts = SandboxRunner.transferScripts("tests-hidden.json", new byte[0]);

        assertEquals(1, scripts.size());
        assertEquals("printf %s '' | base64 -d > /work/tests-hidden.json", scripts.get(0));
        assertArrayEquals(new byte[0], Base64.getDecoder().decode(chunkOf(scripts.get(0))));
    }

    @Test
    void multiByteUtf8RoundTripsAndTheScriptsStayAscii() {
        byte[] content = "class Südländer — 你好 🚀 int[] a = new int[3];".getBytes(StandardCharsets.UTF_8);

        List<String> scripts = SandboxRunner.transferScripts("Solution.java", content);

        assertEquals(1, scripts.size());
        for (char c : scripts.get(0).toCharArray()) {
            assertTrue(c < 128, "scripts must be pure ASCII (base64 payload only)");
        }
        assertArrayEquals(content, Base64.getDecoder().decode(chunkOf(scripts.get(0))));
    }

    @Test
    void unsafeFileNamesAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> SandboxRunner.transferScripts("../etc/passwd", new byte[0]));
        assertThrows(IllegalArgumentException.class,
                () -> SandboxRunner.transferScripts("a b.java", new byte[0]));
        assertThrows(IllegalArgumentException.class,
                () -> SandboxRunner.transferScripts("a;b", new byte[0]));
        assertThrows(IllegalArgumentException.class,
                () -> SandboxRunner.transferScripts("", new byte[0]));
    }

    /** Extracts the base64 chunk from a transfer script. */
    private static String chunkOf(String script) {
        int start = script.indexOf("printf %s '") + "printf %s '".length();
        int end = script.indexOf("' | base64 -d", start);
        return script.substring(start, end);
    }
}