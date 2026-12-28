package com.leetcode150.progress;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Date;
import java.util.List;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.ObjectMapper;

/**
 * Test fixture: a local JWKS endpoint + JWT minting, mirroring the
 * LearningApiIntegrationTest / execution TestJwksServer scaffolding — the
 * progress API is a Spring Security resource server, so integration tests
 * need a real key set and tokens carrying the P4b authority (PROBLEM_VIEW).
 */
final class TestJwksServer {

    static final String KID = "p4b-progress-test-kid";

    private static final ObjectMapper JSON = new ObjectMapper();

    static final KeyPair KEY_PAIR;
    static int port;

    static {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KEY_PAIR = generator.generateKeyPair();

            RSAKey jwk = new RSAKey.Builder((RSAPublicKey) KEY_PAIR.getPublic())
                    .keyID(KID)
                    .algorithm(JWSAlgorithm.RS256)
                    .build();
            String jwksBody = JSON.writeValueAsString(new JWKSet(jwk).toJSONObject(true));

            HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/oauth2/jwks", exchange -> {
                try {
                    byte[] bytes = jwksBody.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (OutputStream output = exchange.getResponseBody()) {
                        output.write(bytes);
                    }
                } finally {
                    exchange.close();
                }
            });
            server.start();
            port = server.getAddress().getPort();
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private TestJwksServer() {
    }

    static String jwkSetUri() {
        return "http://localhost:" + port + "/oauth2/jwks";
    }

    /** Mints a user JWT with the given authorities (roles stay FREE_USER). */
    static String bearer(String... permissions) throws Exception {
        return bearerForSubject(java.util.UUID.randomUUID().toString(), permissions);
    }

    /** Mints a user JWT for a FIXED subject (owner-scoping assertions). */
    static String bearerForSubject(String subject, String... permissions) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(subject)
                .issueTime(new Date())
                .expirationTime(new Date(System.currentTimeMillis() + 3_600_000L))
                .claim("roles", List.of("FREE_USER"))
                .claim("permissions", List.of(permissions))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KID).build(), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) KEY_PAIR.getPrivate()));
        return "Bearer " + jwt.serialize();
    }

    /** The subject of a minted bearer token (the userId the API will see). */
    static String subjectOf(String bearer) throws Exception {
        return SignedJWT.parse(bearer.substring("Bearer ".length())).getJWTClaimsSet().getSubject();
    }
}
