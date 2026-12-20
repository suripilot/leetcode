package com.leetcode150.identity.internal;

import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mailSender;
    private final MailProperties mailProperties;

    SmtpEmailSender(JavaMailSender mailSender, MailProperties mailProperties) {
        this.mailSender = mailSender;
        this.mailProperties = mailProperties;
    }

    @Override
    public void sendVerificationEmail(String to, String displayName, String verificationToken) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailProperties.from());
        message.setTo(to);
        message.setSubject("Verify your LeetCode 150 Academy account");
        message.setText("""
                Hi %s,

                Welcome to LeetCode 150 Academy! Your email verification token is:

                %s

                Activate your account by submitting it:
                POST /api/v1/auth/verify-email?token=<token>

                The token is single-use and expires after 24 hours.
                """.formatted(displayName, verificationToken));
        mailSender.send(message);
    }
}