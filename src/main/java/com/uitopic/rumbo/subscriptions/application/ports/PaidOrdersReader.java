package com.uitopic.rumbo.subscriptions.application.ports;

import com.uitopic.rumbo.subscriptions.interfaces.acl.SubscriptionsActivationFacade.Activation;
import java.time.Instant;
import java.util.List;

/** Read side of the paid orders, without loading their billing data. */
public interface PaidOrdersReader {
  /** Orders paid in {@code [from, to)}, oldest first. */
  List<Activation> paidBetween(Instant from, Instant to);
}
