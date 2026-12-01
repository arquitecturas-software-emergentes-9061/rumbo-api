package com.uitopic.rumbo.communications.application.commandhandlers;

import com.uitopic.rumbo.communications.application.ports.SubscriptionActivations;
import com.uitopic.rumbo.communications.application.ports.SubscriptionActivations.Activation;
import com.uitopic.rumbo.communications.application.ports.SubscriptionNoticeCutoff;
import com.uitopic.rumbo.communications.domain.model.commands.CreateNotificationCommand;
import com.uitopic.rumbo.communications.domain.model.valueobjects.NotificationType;
import com.uitopic.rumbo.communications.domain.repositories.NotificationRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Creates the notices of paid subscriptions that could not be created when they were paid. The payment committed and
 * the provider got its answer, so nothing else would try again.
 *
 * <ul>
 *   <li>It looks at the last {@code window}, and never before notices were identified by their event.</li>
 *   <li>The last {@code grace} is left to the listener of the event, which is the usual way.</li>
 *   <li>Each notice has its own transaction and the date of its payment; one that fails is tried on the next run.</li>
 * </ul>
 */
@Service
public class ReconcileSubscriptionNoticesCommandHandler {
  private static final Logger LOGGER = LoggerFactory.getLogger(ReconcileSubscriptionNoticesCommandHandler.class);

  private final SubscriptionActivations activations;
  private final SubscriptionNoticeCutoff cutoff;
  private final NotificationRepository notifications;
  private final CreateNotificationCommandHandler commands;
  private final Clock clock;
  private final Duration window;
  private final Duration grace;

  public ReconcileSubscriptionNoticesCommandHandler(SubscriptionActivations activations,
      SubscriptionNoticeCutoff cutoff, NotificationRepository notifications,
      CreateNotificationCommandHandler commands, Clock clock,
      @Value("${rumbo.communications.subscription-notices.reconciliation.window:P7D}") Duration window,
      @Value("${rumbo.communications.subscription-notices.reconciliation.grace:PT2M}") Duration grace) {
    this.activations = activations;
    this.cutoff = cutoff;
    this.notifications = notifications;
    this.commands = commands;
    this.clock = clock;
    this.window = window;
    this.grace = grace;
  }

  /** @return notices created by this run */
  public int handle() {
    Instant now = clock.instant();
    Instant from = now.minus(window);
    Instant identified = cutoff.since();
    if (identified.isAfter(from)) from = identified;
    Instant to = now.minus(grace);
    if (!from.isBefore(to)) return 0;
    int created = 0;
    for (Activation activation : activations.paidBetween(from, to)) {
      if (recover(activation)) created++;
    }
    return created;
  }

  private boolean recover(Activation activation) {
    try {
      // Read before opening the transaction of the notice: almost every activation already has its own.
      if (notifications.existsForSource(activation.eventId(), activation.ownerUserId())) return false;
      return commands.handle(new CreateNotificationCommand(activation.ownerUserId(),
          NotificationType.SUBSCRIPTION_ACTIVATED, activation.planCode(), activation.eventId(), activation.paidAt()));
    } catch (RuntimeException failure) {
      LOGGER.error("Could not recover the subscription notice of order {}; the next run tries again",
          activation.eventId(), failure);
      return false;
    }
  }
}
