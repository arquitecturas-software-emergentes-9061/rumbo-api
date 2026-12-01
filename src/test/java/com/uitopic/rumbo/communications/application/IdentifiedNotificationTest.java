package com.uitopic.rumbo.communications.application;

import com.uitopic.rumbo.communications.application.commandhandlers.CreateNotificationCommandHandler;
import com.uitopic.rumbo.communications.domain.model.aggregates.Notification;
import com.uitopic.rumbo.communications.domain.model.commands.CreateNotificationCommand;
import com.uitopic.rumbo.communications.domain.model.valueobjects.NotificationType;
import com.uitopic.rumbo.communications.domain.repositories.NotificationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Notifications identified by the event that produced them. */
class IdentifiedNotificationTest {
  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private final NotificationRepository notifications = mock(NotificationRepository.class);
  private final CreateNotificationCommandHandler handler =
      new CreateNotificationCommandHandler(notifications, Clock.fixed(NOW, ZoneOffset.UTC));
  private final UUID user = UUID.randomUUID();
  private final UUID event = UUID.randomUUID();

  @Test
  void anEventAlreadyNotifiedIsNotEvenAttempted() {
    when(notifications.existsForSource(event, user)).thenReturn(true);

    assertThat(handler.handle(command(event, null))).isFalse();

    verify(notifications, never()).save(any());
  }

  @Test
  void aNewEventIsStoredWithItsIdentityAndTheCurrentDate() {
    when(notifications.save(any())).thenAnswer(call -> call.getArgument(0));

    assertThat(handler.handle(command(event, null))).isTrue();

    verify(notifications).save(argThat((Notification stored) -> event.equals(stored.sourceEventId())
        && NOW.equals(stored.createdAt())));
    verify(notifications, never()).backdate(any(), any());
  }

  @Test
  void withoutIdentityNothingIsLookedUp() {
    handler.handle(command(null, null));

    verify(notifications, never()).existsForSource(any(), any());
    verify(notifications).save(argThat((Notification stored) -> stored.sourceEventId() == null));
  }

  private CreateNotificationCommand command(UUID source, Instant at) {
    return new CreateNotificationCommand(user, NotificationType.SUBSCRIPTION_ACTIVATED, "BASIC", source, at);
  }
}
