package com.uitopic.rumbo.communications.infrastructure;

import com.uitopic.rumbo.communications.application.commandhandlers.ReconcileSubscriptionNoticesCommandHandler;
import com.uitopic.rumbo.communications.infrastructure.scheduling.SubscriptionNoticeReconciliationScheduler;
import java.io.IOException;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Switch of the job that recovers subscription notices. */
class SubscriptionNoticeReconciliationSchedulerTest {
  private static final String PREFIX = "rumbo.communications.subscription-notices.reconciliation.";

  private final ReconcileSubscriptionNoticesCommandHandler notices =
      mock(ReconcileSubscriptionNoticesCommandHandler.class);
  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withBean(ReconcileSubscriptionNoticesCommandHandler.class, () -> notices)
      .withUserConfiguration(SubscriptionNoticeReconciliationScheduler.class);

  @Test
  void itRunsOnlyWhenItIsOn() {
    runner.withPropertyValues(PREFIX + "enabled=true")
        .run(context -> assertThat(context).hasSingleBean(SubscriptionNoticeReconciliationScheduler.class));
    runner.withPropertyValues(PREFIX + "enabled=false")
        .run(context -> assertThat(context).doesNotHaveBean(SubscriptionNoticeReconciliationScheduler.class));
    runner.run(context -> assertThat(context).doesNotHaveBean(SubscriptionNoticeReconciliationScheduler.class));
  }

  @Test
  void applicationPropertiesDeclareItsSwitchAndLimits() throws IOException {
    Properties properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));

    assertThat(properties.getProperty(PREFIX + "enabled"))
        .isEqualTo("${SUBSCRIPTION_NOTICES_RECONCILIATION_ENABLED:true}");
    assertThat(properties.getProperty(PREFIX + "interval")).isEqualTo("PT5M");
    assertThat(properties.getProperty(PREFIX + "window")).isEqualTo("P7D");
    assertThat(properties.getProperty(PREFIX + "grace")).isEqualTo("PT2M");
  }

  @Test
  void aFailureDoesNotStopTheSchedule() {
    when(notices.handle()).thenThrow(new IllegalStateException("database down"));

    assertThatCode(() -> new SubscriptionNoticeReconciliationScheduler(notices).recoverLostNotices())
        .doesNotThrowAnyException();
  }
}
