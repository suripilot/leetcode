package com.leetcode150.identity.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.interfaces.RSAPrivateKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Service;

import com.leetcode150.identity.internal.jwt.JwtSigningKey;
import com.leetcode150.identity.internal.jwt.JwtSigningKeyResolver;
import com.leetcode150.identity.internal.rbac.UserRoleSnapshot;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

@Service
public class TokenService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final JwtProperties jwtProperties;
    private final JwtSigningKeyResolver signingKeyResolver;

    TokenService(JwtProperties jwtProperties, JwtSigningKeyResolver signingKeyResolver) {
        this.jwtProperties = jwtProperties;
        this.signingKeyResolver = signingKeyResolver;
    }

    public String issueAccessToken(UserEntity user, UserRoleSnapshot snapshot) {
        JwtSigningKey signingKey = signingKeyResolver.key();
        Instant now = Instant.now();
        Instant expiry = now.plus(jwtProperties.accessTokenTtl());
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(user.getId().toString())
                .issuer(jwtProperties.issuer())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(expiry))
                .claim("email", user.getEmail())
                .claim("name", user.getDisplayName())
                .claim("roles", List.copyOf(snapshot.roles()))
                .claim("permissions", List.copyOf(snapshot.permissions()))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256)
                .keyID(signingKey.keyId())
                .type(JOSEObjectType.JWT)
                .build(), claims);
        try {
            RSASSASigner signer = new RSASSASigner((RSAPrivateKey) signingKey.privateKey());
            jwt.sign(signer);
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Cannot sign access token", e);
        }
    }

    public static String newOpaqueToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}