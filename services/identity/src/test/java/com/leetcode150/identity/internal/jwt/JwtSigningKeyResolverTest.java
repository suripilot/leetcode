package com.leetcode150.identity.internal.jwt;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.RSAPrivateKey;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtSigningKeyResolverTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PRIVATE_KEY_FIELD = "leetcode150.jwt.private-key";
    private static final String KEY_ID_FIELD = "leetcode150.jwt.key-id";

    private HttpServer server;
    private String baseUrl;
    private final Map<String, Object> storedData = new LinkedHashMap<>();
    private final AtomicInteger getCalls = new AtomicInteger();
    private final AtomicInteger putCalls = new AtomicInteger();
    private volatile boolean hideAfterWrite;
    private volatile boolean failWith500;
    private volatile String lastVaultToken;
    private volatile String lastPutBody;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v1/secret/data/identity-jwt", exchange -> {
            try {
                String method = exchange.getRequestMethod();
                if ("GET".equalsIgnoreCase(method)) {
                    getCalls.incrementAndGet();
                    lastVaultToken = exchange.getRequestHeaders().getFirst("X-Vault-Token");
                    if (failWith500) {
                        exchange.sendResponseHeaders(500, -1);
                    } else if (storedData.isEmpty() || hideAfterWrite) {
                        exchange.sendResponseHeaders(404, -1);
                    } else {
                        respond(exchange, 200,
                                JSON.writeValueAsString(Map.of("data", Map.of("data", new LinkedHashMap<>(storedData)))));
                    }
                } else if ("PUT".equalsIgnoreCase(method)) {
                    putCalls.incrementAndGet();
                    lastPutBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    JsonNode data = JSON.readTree(lastPutBody).get("data");
                    storedData.clear();
                    if (data != null && !hideAfterWrite) {
                        for (String name : data.propertyNames()) {
                            storedData.put(name, data.get(name).asText());
                        }
                    }
                    exchange.sendResponseHeaders(204, -1);
                } else {
                    exchange.sendResponseHeaders(405, -1);
                }
            } catch (Exception e) {
                try {
                    exchange.sendResponseHeaders(500, -1);
                } catch (IOException ignored) {
                    // connection already gone
                }
            } finally {
                exchange.close();
            }
        });
        server.start();
        baseUrl = "http://localhost:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static String seedBase64Key() {
        KeyPair keyPair = JwtSigningKey.generateRsaKeyPair();
        return JwtSigningKey.toBase64((RSAPrivateKey) keyPair.getPrivate());
    }

    @Test
    void readsPreSeededKeyFromVault() {
        String encodedKey = seedBase64Key();
        storedData.put(PRIVATE_KEY_FIELD, encodedKey);
        storedData.put(KEY_ID_FIELD, "kid-seed");

        JwtSigningKey key = new JwtSigningKeyResolver(baseUrl, "test-vault-token").key();

        assertEquals("kid-seed", key.keyId());
        assertEquals(JwtSigningKey.fromBase64(encodedKey, "kid-seed").publicKey().getModulus(),
                key.publicKey().getModulus());
        assertEquals("test-vault-token", lastVaultToken);
        assertEquals(1, getCalls.get());
        assertEquals(0, putCalls.get());
    }

    @Test
    void generatesAndBootstrapsKeyWhenVaultIsEmpty() throws Exception {
        JwtSigningKey key = new JwtSigningKeyResolver(baseUrl, "test-vault-token").key();

        assertEquals(1, putCalls.get());
        assertEquals(2, getCalls.get());
        assertNotNull(lastPutBody);
        JsonNode written = JSON.readTree(lastPutBody).get("data");
        assertNotNull(written);
        assertNotNull(written.get(PRIVATE_KEY_FIELD));
        assertEquals(written.get(KEY_ID_FIELD).asText(), key.keyId());
        assertEquals(JwtSigningKey.fromBase64(written.get(PRIVATE_KEY_FIELD).asText(), key.keyId())
                .publicKey().getModulus(), key.publicKey().getModulus());
    }

    @Test
    void failsWhenKeyIsNotReadableAfterWrite() {
        hideAfterWrite = true;

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> new JwtSigningKeyResolver(baseUrl, "test-vault-token"));

        assertTrue(exception.getMessage().contains("bootstrap failed"));
        assertEquals(1, putCalls.get());
    }

    @Test
    void failsOnVaultServerError() {
        failWith500 = true;

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> new JwtSigningKeyResolver(baseUrl, "test-vault-token"));

        assertTrue(exception.getMessage().contains("Vault returned status 500"));
    }

    @Test
    void failsFastWhenVaultIsUnreachable() throws IOException {
        int freePort;
        try (ServerSocket socket = new ServerSocket(0)) {
            freePort = socket.getLocalPort();
        }

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> new JwtSigningKeyResolver("http://localhost:" + freePort, "test-vault-token"));

        assertTrue(exception.getMessage().contains("Vault unreachable"));
    }
}