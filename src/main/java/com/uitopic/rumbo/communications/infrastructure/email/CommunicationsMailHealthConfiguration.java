package com.uitopic.rumbo.communications.infrastructure.email;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.actuate.mail.MailHealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** One SMTP health contributor for both delivery paths; disabled mail never needs an SMTP server. */
@Configuration(proxyBeanMethods = false)
public class CommunicationsMailHealthConfiguration {
  @Bean
  HealthIndicator mailHealthIndicator(JavaMailSenderImpl mail,
      @Value("${rumbo.communications.recovery-mail.enabled:false}") boolean recoveryEnabled,
      @Value("${rumbo.communications.email.enabled:false}") boolean operationalEnabled) {
    return recoveryEnabled || operationalEnabled ? new MailHealthIndicator(mail)
        : () -> Health.up().withDetail("delivery", "disabled").build();
  }
}
