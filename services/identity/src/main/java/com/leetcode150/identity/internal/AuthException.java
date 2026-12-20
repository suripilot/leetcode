package com.leetcode150.identity.internal;

public class AuthException extends RuntimeException {

    public enum Kind {
        INVALID_CREDENTIALS,
        EMAIL_NOT_VERIFIED,
        ACCOUNT_LOCKED,
        INVALID_REFRESH_TOKEN,
        INVALID_VERIFICATION_TOKEN,
        EMAIL_TAKEN,
        SERVICE_UNAVAILABLE
    }

    private final Kind kind;

    AuthException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    AuthException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind getKind() {
        return kind;
    }

    public static AuthException invalidCredentials() {
        return new AuthException(Kind.INVALID_CREDENTIALS, "Invalid email or password");
    }

    public static AuthException emailNotVerified() {
        return new AuthException(Kind.EMAIL_NOT_VERIFIED, "Email address is not verified");
    }

    public static AuthException accountLocked() {
        return new AuthException(Kind.ACCOUNT_LOCKED, "Account is temporarily locked");
    }

    public static AuthException invalidRefreshToken() {
        return new AuthException(Kind.INVALID_REFRESH_TOKEN, "Refresh token is invalid or expired");
    }

    public static AuthException invalidVerificationToken() {
        return new AuthException(Kind.INVALID_VERIFICATION_TOKEN, "Verification token is invalid or expired");
    }

    public static AuthException emailTaken() {
        return new AuthException(Kind.EMAIL_TAKEN, "Email is already registered");
    }

    public static AuthException serviceUnavailable(Throwable cause) {
        return new AuthException(Kind.SERVICE_UNAVAILABLE,
                "Authentication dependency is unavailable; request failed closed", cause);
    }
}