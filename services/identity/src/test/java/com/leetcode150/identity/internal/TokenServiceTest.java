package com.leetcode150.identity.internal;

import java.security.KeyPair;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.leetcode150.identity.internal.jwt.JwtSigningKey;
import com.leetcode150.identity.internal.jwt.JwtSigningKeyResolver;
import com.leetcode150.identity.internal.rbac.UserRoleSnapshot;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TokenServiceTest {

    private JwtSigningKey signingKey;
    private TokenService tokenService;

    @BeforeEach
    void setUp() {
        KeyPair keyPair = JwtSigningKey.generateRsaKeyPair();
        String encodedKey = JwtSigningKey.toBase64((RSAPrivateKey) keyPair.getPrivate());
        signingKey = JwtSigningKey.fromBase64(encodedKey, "kid-abc");
        RSAPublicKey generatedPublic = (RSAPublicKey) keyPair.getPublic();
        assertEquals(generatedPublic.getModulus(), signingKey.publicKey().getModulus());
        assertEquals(generatedPublic.getPublicExponent(), signingKey.publicKey().getPublicExponent());

        JwtSigningKeyResolver resolver = mock(JwtSigningKeyResolver.class);
        when(resolver.key()).thenReturn(signingKey);
        tokenService = new TokenService(
                new JwtProperties("https://identity.test", Duration.ofMinutes(15), Duration.ofDays(7)), resolver);
    }

    @Test
    void issueAccessTokenProducesVerifiableRs256Token() throws Exception {
        UUID userId = UUID.randomUUID();
        UserEntity user = UserEntity.pendingVerification(userId, "user@example.com", "User");
        user.markEmailVerified();
        UserRoleSnapshot snapshot = new UserRoleSnapshot(Set.of("FREE_USER"), Set.of("PROBLEM_VIEW"));

        String token = tokenService.issueAccessToken(user, snapshot);

        SignedJWT jwt = SignedJWT.parse(token);
        assertEquals(JWSAlgorithm.RS256, jwt.getHeader().getAlgorithm());
        assertEquals("kid-abc", jwt.getHeader().getKeyID());
        assertTrue(jwt.verify(new RSASSAVerifier(signingKey.publicKey())));

        JWTClaimsSet claims = jwt.getJWTClaimsSet();
        assertEquals(userId.toString(), claims.getSubject());
        assertEquals("https://identity.test", claims.getIssuer());
        assertEquals("user@example.com", claims.getStringClaim("email"));
        assertEquals("User", claims.getStringClaim("name"));
        assertEquals(List.of("FREE_USER"), claims.getStringListClaim("roles"));
        assertEquals(List.of("PROBLEM_VIEW"), claims.getStringListClaim("permissions"));
        assertTrue(claims.getExpirationTime().toInstant().isAfter(claims.getIssueTime().toInstant()));
    }

    @Test
    void tokenSignedWithAnotherKeyFailsVerification() throws Exception {
        UUID userId = UUID.randomUUID();
        UserEntity user = UserEntity.pendingVerification(userId, "user@example.com", "User");
        UserRoleSnapshot snapshot = new UserRoleSnapshot(Set.of("FREE_USER"), Set.of());

        String token = tokenService.issueAccessToken(user, snapshot);
        SignedJWT parsed = SignedJWT.parse(token);

        KeyPair foreignPair = JwtSigningKey.generateRsaKeyPair();
        JwtSigningKey foreignKey = JwtSigningKey.fromBase64(
                JwtSigningKey.toBase64((RSAPrivateKey) foreignPair.getPrivate()), "foreign-kid");
        SignedJWT foreign = new SignedJWT(parsed.getHeader(), parsed.getJWTClaimsSet());
        foreign.sign(new RSASSASigner((RSAPrivateKey) foreignKey.privateKey()));

        assertFalse(foreign.verify(new RSASSAVerifier(signingKey.publicKey())));
        assertNotEquals(token, foreign.serialize());
    }

    @Test
    void sha256HexMatchesKnownVector() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                TokenService.sha256Hex("abc"));
        assertEquals(TokenService.sha256Hex("abc"),
                TokenService.sha256Hex("abc"));
    }

    @Test
    void newOpaqueTokenIsUniqueUrlSafeAndFixedLength() {
        String first = TokenService.newOpaqueToken();
        String second = TokenService.newOpaqueToken();

        assertNotEquals(first, second);
        assertTrue(first.matches("[A-Za-z0-9_-]+"));
        assertEquals(43, first.length());
    }

    @Test
    void issueAccessTokenUsesConfiguredExpiry() throws Exception {
        UUID userId = UUID.randomUUID();
        UserEntity user = UserEntity.pendingVerification(userId, "user@example.com", "User");
        Instant before = Instant.now();

        String token = tokenService.issueAccessToken(user,
                new UserRoleSnapshot(Set.of("FREE_USER"), Set.of()));

        JWTClaimsSet claims = SignedJWT.parse(token).getJWTClaimsSet();
        Date issueTime = claims.getIssueTime();
        Date expirationTime = claims.getExpirationTime();
        assertTrue(!issueTime.toInstant().isBefore(Date.from(before.minusSeconds(5)).toInstant()));
        assertEquals(Duration.ofMinutes(15).getSeconds(),
                expirationTime.toInstant().getEpochSecond() - issueTime.toInstant().getEpochSecond());
    }
}