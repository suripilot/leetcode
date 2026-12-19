package com.leetcode150.platform.identity.internal.web;

import com.leetcode150.platform.identity.api.AuthResponse;
import com.leetcode150.platform.identity.api.LoginRequest;
import com.leetcode150.platform.identity.api.RefreshRequest;
import com.leetcode150.platform.identity.api.RegisterRequest;
import com.leetcode150.platform.identity.api.RegistrationResult;
import com.leetcode150.platform.identity.internal.AuthService;
import com.leetcode150.platform.identity.internal.AuthException;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegistrationResult register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.refresh(request);
    }

    @PostMapping("/verify-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyEmail(@RequestParam String token) {
        authService.verifyEmail(token);
    }

    @ExceptionHandler(AuthException.class)
    public ProblemDetail handleAuthException(AuthException ex) {
        HttpStatus status = switch (ex.getKind()) {
            case INVALID_CREDENTIALS -> HttpStatus.UNAUTHORIZED;
            case EMAIL_NOT_VERIFIED -> HttpStatus.FORBIDDEN;
            case ACCOUNT_LOCKED -> HttpStatus.LOCKED;
            case INVALID_REFRESH_TOKEN, INVALID_VERIFICATION_TOKEN -> HttpStatus.UNAUTHORIZED;
            case EMAIL_TAKEN -> HttpStatus.CONFLICT;
        };
        return ProblemDetail.forStatusAndDetail(status, ex.getMessage());
    }
}