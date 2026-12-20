package com.leetcode150.identity.internal.jwt;

import java.security.KeyPair;
import java.security.interfaces.RSAPrivateKey;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class JwtSigningKeyResolver {

    static final String KV_DATA_PATH = "/v1/secret/data/identity-jwt";
    static final String PRIVATE_KEY_FIELD = "leetcode150.jwt.private-key";
    static final String KEY_ID_FIELD = "leetcode150.jwt.key-id";

    private static final Logger log = LoggerFactory.getLogger(JwtSigningKeyResolver.class);

    private final JwtSigningKey key;

    public JwtSigningKeyResolver(
            @Value("${spring.cloud.vault.uri:http://localhost:8200}") String vaultUri,
            @Value("${spring.cloud.vault.token:}") String vaultToken) {
        this.key = resolve(vaultUri, vaultToken);
    }

    public JwtSigningKey key() {
        return key;
    }

    private static JwtSigningKey resolve(String vaultUri, String vaultToken) {
        RestClient vault = buildVaultClient(vaultUri, vaultToken);
        Map<String, Object> stored = readStoredKey(vault);
        if (stored != null && stored.get(PRIVATE_KEY_FIELD) != null && stored.get(KEY_ID_FIELD) != null) {
            log.info("JWT signing key resolved from Vault (kid={})", stored.get(KEY_ID_FIELD));
            return JwtSigningKey.fromBase64((String) stored.get(PRIVATE_KEY_FIELD), (String) stored.get(KEY_ID_FIELD));
        }
        KeyPair keyPair = JwtSigningKey.generateRsaKeyPair();
        String encodedKey = JwtSigningKey.toBase64((RSAPrivateKey) keyPair.getPrivate());
        String generatedKeyId = JwtSigningKey.newKeyId();
        writeKey(vault, encodedKey, generatedKeyId);
        Map<String, Object> confirmed = readStoredKey(vault);
        if (confirmed == null || confirmed.get(PRIVATE_KEY_FIELD) == null) {
            throw new IllegalStateException(
                    "JWT signing key bootstrap failed: key not readable from Vault after write");
        }
        log.info("JWT signing key generated and stored in Vault; using the value Vault holds (kid={})",
                confirmed.get(KEY_ID_FIELD));
        return JwtSigningKey.fromBase64((String) confirmed.get(PRIVATE_KEY_FIELD), (String) confirmed.get(KEY_ID_FIELD));
    }

    private static RestClient buildVaultClient(String vaultUri, String vaultToken) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout((int) Duration.ofSeconds(2).toMillis());
        requestFactory.setReadTimeout((int) Duration.ofSeconds(3).toMillis());
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(vaultUri)
                .requestFactory(requestFactory);
        if (vaultToken != null && !vaultToken.isBlank()) {
            builder.defaultHeader("X-Vault-Token", vaultToken);
        }
        return builder.build();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readStoredKey(RestClient vault) {
        Map<String, Object> body;
        try {
            body = vault.get()
                    .uri(KV_DATA_PATH)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {
                    });
        } catch (HttpClientErrorException.NotFound e) {
            return null;
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("Vault returned status " + e.getStatusCode().value()
                    + " reading " + KV_DATA_PATH, e);
        } catch (RestClientException e) {
            throw new IllegalStateException(
                    "Vault unreachable while resolving the JWT signing key; pre-seed " + KV_DATA_PATH, e);
        }
        if (body == null) {
            return null;
        }
        Map<String, Object> data = (Map<String, Object>) body.get("data");
        return data == null ? null : (Map<String, Object>) data.get("data");
    }

    private static void writeKey(RestClient vault, String encodedKey, String keyId) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(PRIVATE_KEY_FIELD, encodedKey);
        data.put(KEY_ID_FIELD, keyId);
        try {
            vault.method(HttpMethod.PUT)
                    .uri(KV_DATA_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("data", data))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            throw new IllegalStateException(
                    "Cannot bootstrap JWT signing key: Vault write to " + KV_DATA_PATH
                            + " failed; in production pre-seed the key pair via the operator runbook", e);
        }
    }
}