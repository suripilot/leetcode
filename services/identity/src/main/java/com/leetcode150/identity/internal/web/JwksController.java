package com.leetcode150.identity.internal.web;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.leetcode150.identity.internal.jwt.JwtSigningKeyResolver;

@RestController
public class JwksController {

    private final JwtSigningKeyResolver signingKeyResolver;

    JwksController(JwtSigningKeyResolver signingKeyResolver) {
        this.signingKeyResolver = signingKeyResolver;
    }

    @GetMapping("/oauth2/jwks")
    public Map<String, Object> jwks() {
        return signingKeyResolver.key().jwksJson();
    }
}