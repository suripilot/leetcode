package com.leetcode150.identity.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "leetcode150.mail")
public record MailProperties(@DefaultValue("no-reply@leetcode150.dev") String from) {
}