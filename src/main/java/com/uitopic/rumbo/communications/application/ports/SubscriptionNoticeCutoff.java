package com.uitopic.rumbo.communications.application.ports;

import java.time.Instant;

/** Since when the notices of subscriptions are identified by their event. Earlier ones cannot be recognized. */
public interface SubscriptionNoticeCutoff {
  Instant since();
}
