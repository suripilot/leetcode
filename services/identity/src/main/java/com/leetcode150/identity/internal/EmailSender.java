package com.leetcode150.identity.internal;

public interface EmailSender {

    void sendVerificationEmail(String to, String displayName, String verificationToken);
}