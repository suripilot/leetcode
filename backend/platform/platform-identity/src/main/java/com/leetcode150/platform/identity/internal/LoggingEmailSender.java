package com.leetcode150.platform.identity.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public void sendVerificationEmail(String to, String displayName, String verificationToken) {
        log.info("Verification email for {} <{}>: token={} (dev sender; wire a real mailer for prod)",
                displayName, to, verificationToken);
    }
}