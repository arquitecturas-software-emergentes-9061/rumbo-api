package com.uitopic.rumbo.subscriptions.interfaces.acl;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Stable read-only Subscriptions contract: the activations produced by payments, for other bounded contexts. */
public interface SubscriptionsActivationFacade {
  /** Activations paid in {@code [from, to)}, oldest first. A plan granted without a payment has none. */
  List<Activation> paidBetween(Instant from, Instant to);

  /** @param paymentOrderId order that activated the plan, the same id {@code SubscriptionActivatedEvent} carries */
  record Activation(UUID paymentOrderId, UUID ownerUserId, String planCode, Instant paidAt) { }
}
