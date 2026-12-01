package com.uitopic.rumbo.communications.infrastructure.acl;

import com.uitopic.rumbo.communications.application.ports.SubscriptionActivations;
import com.uitopic.rumbo.subscriptions.interfaces.acl.SubscriptionsActivationFacade;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/** Reads the activations through the public contract of Subscriptions. */
@Component
public class SubscriptionsActivationDirectory implements SubscriptionActivations {
  private final SubscriptionsActivationFacade subscriptions;

  public SubscriptionsActivationDirectory(SubscriptionsActivationFacade subscriptions) {
    this.subscriptions = subscriptions;
  }

  @Override
  public List<Activation> paidBetween(Instant from, Instant to) {
    return subscriptions.paidBetween(from, to).stream()
        .map(paid -> new Activation(paid.paymentOrderId(), paid.ownerUserId(), paid.planCode(), paid.paidAt()))
        .toList();
  }
}
