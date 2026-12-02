package com.uitopic.rumbo.communications.infrastructure;

import com.uitopic.rumbo.communications.application.ports.EmailNotificationSender;
import com.uitopic.rumbo.communications.application.ports.PasswordRecoveryDelivery;
import com.uitopic.rumbo.communications.infrastructure.email.CommunicationsMailHealthConfiguration;
import com.uitopic.rumbo.communications.infrastructure.email.SmtpEmailNotificationSender;
import com.uitopic.rumbo.communications.infrastructure.email.SmtpPasswordRecoveryDelivery;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.autoconfigure.mail.MailHealthContributorAutoConfiguration;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.actuate.health.Status;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PasswordRecoveryMailWiringTest {
  @Test
  void deliveryFlagsAreIndependentAndOnlyEnabledMailChecksSmtp() throws Exception {
    for (boolean recovery : new boolean[]{false, true}) {
      for (boolean operational : new boolean[]{false, true}) {
        var smtp = mock(JavaMailSenderImpl.class);
        new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MailHealthContributorAutoConfiguration.class))
            .withUserConfiguration(CommunicationsMailHealthConfiguration.class,
                SmtpEmailNotificationSender.class, SmtpPasswordRecoveryDelivery.class)
            .withBean(JavaMailSenderImpl.class, () -> smtp)
            .withPropertyValues("rumbo.communications.recovery-mail.enabled=" + recovery,
                "rumbo.communications.email.enabled=" + operational,
                "rumbo.communications.email.from=shared@rumbo.test",
                "rumbo.communications.recovery-mail.from=recovery@rumbo.test",
                "rumbo.communications.recovery-mail.reset-page=https://rumbo.test/restablecer-clave")
            .run(context -> {
              assertThat(context).hasNotFailed();
              assertThat(context.getBeansOfType(EmailNotificationSender.class)).hasSize(operational ? 1 : 0);
              assertThat(context.getBeansOfType(PasswordRecoveryDelivery.class)).hasSize(recovery ? 1 : 0);
              assertThat(context.getBeansOfType(HealthIndicator.class)).hasSize(1);
              assertThat(context.getBean("mailHealthIndicator", HealthIndicator.class).health().getStatus())
                  .isEqualTo(Status.UP);
              if (recovery || operational) verify(smtp).testConnection();
              else verify(smtp, never()).testConnection();
              if (recovery) {
                context.getBean(PasswordRecoveryDelivery.class).send("visitor@rumbo.test", "private-token", Instant.now());
                var delivered = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
                verify(smtp).send(delivered.capture());
                assertThat(delivered.getValue().getFrom()).isEqualTo(operational ? "shared@rumbo.test" : "recovery@rumbo.test");
                assertThat(delivered.getValue().getText()).contains("?token=private-token");
              } else verify(smtp, never()).send(any(SimpleMailMessage.class));
            });
      }
    }
  }
}
