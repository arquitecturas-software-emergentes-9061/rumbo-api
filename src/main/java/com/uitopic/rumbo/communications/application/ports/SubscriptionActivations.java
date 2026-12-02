package com.uitopic.rumbo.communications.application.ports;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Paid activations of plans. Communications reads them from Subscriptions without sharing its model. */
public interface SubscriptionActivations {
  /** Activations paid in {@code [from, to)}, oldest first. */
  List<Activation> paidBetween(Instant from, Instant to);

  record Activation(UUID eventId, UUID ownerUserId, String planCode, Instant paidAt) { }
}
