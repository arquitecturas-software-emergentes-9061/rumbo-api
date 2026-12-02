package com.uitopic.rumbo.communications.domain.model.commands;

import com.uitopic.rumbo.communications.domain.model.valueobjects.NotificationType;

import java.time.Instant;
import java.util.UUID;

/**
 * @param sourceEventId event that produced it, so it is created once; {@code null} if the event has no identity
 * @param occurredAt instant of the event, or {@code null} for now
 */
public record CreateNotificationCommand(UUID recipientUserId, NotificationType type, String detail,
                                        UUID sourceEventId, Instant occurredAt) {
  public CreateNotificationCommand(UUID recipientUserId, NotificationType type, String detail) {
    this(recipientUserId, type, detail, null, null);
  }
}
