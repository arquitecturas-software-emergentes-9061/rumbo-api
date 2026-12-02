package com.uitopic.rumbo.communications.infrastructure.scheduling;

import com.uitopic.rumbo.communications.application.commandhandlers.ReconcileSubscriptionNoticesCommandHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Recovers lost subscription notices every {@code rumbo.communications.subscription-notices.reconciliation.interval}.
 * Off with {@code rumbo.communications.subscription-notices.reconciliation.enabled=false}.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "rumbo.communications.subscription-notices.reconciliation.enabled", havingValue = "true")
public class SubscriptionNoticeReconciliationScheduler {
  private static final Logger LOGGER = LoggerFactory.getLogger(SubscriptionNoticeReconciliationScheduler.class);

  private final ReconcileSubscriptionNoticesCommandHandler notices;

  public SubscriptionNoticeReconciliationScheduler(ReconcileSubscriptionNoticesCommandHandler notices) {
    this.notices = notices;
  }

  @Scheduled(fixedDelayString = "${rumbo.communications.subscription-notices.reconciliation.interval:PT5M}",
      initialDelayString = "${rumbo.communications.subscription-notices.reconciliation.interval:PT5M}")
  public void recoverLostNotices() {
    try {
      int created = notices.handle();
      if (created > 0) LOGGER.info("Recovered {} subscription notices", created);
    } catch (RuntimeException failure) {
      LOGGER.error("The subscription notice job failed; it runs again on its next schedule", failure);
    }
  }
}
