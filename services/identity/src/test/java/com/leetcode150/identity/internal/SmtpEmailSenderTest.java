package com.leetcode150.identity.internal;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class SmtpEmailSenderTest {

    @Test
    void sendsVerificationEmailWithTokenAndInstructions() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        SmtpEmailSender sender = new SmtpEmailSender(mailSender, new MailProperties("no-reply@leetcode150.dev"));

        sender.sendVerificationEmail("user@example.com", "Ada", "tok123");

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage message = captor.getValue();

        assertEquals("no-reply@leetcode150.dev", message.getFrom());
        assertArrayEquals(new String[] {"user@example.com"}, message.getTo());
        assertTrue(message.getSubject().contains("Verify"));
        assertTrue(message.getText().contains("tok123"));
        assertTrue(message.getText().contains("Ada"));
        assertTrue(message.getText().contains("POST /api/v1/auth/verify-email?token="));
        assertTrue(message.getText().contains("expires after 24 hours"));
    }
}