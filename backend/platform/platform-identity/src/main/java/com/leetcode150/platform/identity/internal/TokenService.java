package com.leetcode150.platform.identity.internal;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import com.leetcode150.platform.rbac.api.UserRoleFacade;
import org.springframework.stereotype.Service;

@Service
public class TokenService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final JwtProperties jwtProperties;
    private final UserRoleFacade userRoleFacade;
    private final MACSigner signer;

    TokenService(JwtProperties jwtProperties, UserRoleFacade userRoleFacade) {
        this.jwtProperties = jwtProperties;
        this.userRoleFacade = userRoleFacade;
        byte[] secret = jwtProperties.secret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalStateException("leetcode150.jwt.secret must be at least 32 bytes");
        }
        try {
            this.signer = new MACSigner(secret);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot initialize JWT signer", e);
        }
    }

    public String issueAccessToken(UserEntity user) {
        Instant now = Instant.now();
        Instant expiry = now.plus(jwtProperties.accessTokenTtl());
        Set<String> roles = userRoleFacade.roleNames(user.getId());
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(user.getId().toString())
                .issuer(jwtProperties.issuer())
                .issueTime(java.util.Date.from(now))
                .expirationTime(java.util.Date.from(expiry))
                .claim("email", user.getEmail())
                .claim("name", user.getDisplayName())
                .claim("roles", List.copyOf(roles))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256)
                .type(JOSEObjectType.JWT)
                .build(), claims);
        try {
            jwt.sign(signer);
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Cannot serialize access token", e);
        }
    }

    public static String newOpaqueToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String sha256Hex(String value) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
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