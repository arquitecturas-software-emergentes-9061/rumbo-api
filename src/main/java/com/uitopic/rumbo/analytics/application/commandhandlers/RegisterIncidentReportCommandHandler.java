package com.uitopic.rumbo.analytics.application.commandhandlers;

import com.uitopic.rumbo.analytics.domain.exceptions.FeedbackConflictException;
import com.uitopic.rumbo.analytics.domain.model.aggregates.IncidentReport;
import com.uitopic.rumbo.analytics.domain.model.commands.RegisterIncidentReportCommand;
import com.uitopic.rumbo.analytics.domain.repositories.IncidentReportRepository;
import java.time.Clock;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registers an incident report and publishes its event in the same transaction, so the event reaches its listeners only if it was
 * stored (TS-31). Sending it again stores nothing, but publishes the event again: its listeners discard what they
 * already processed, so a retry also recovers a listener that failed.
 */
@Service
public class RegisterIncidentReportCommandHandler {
  private final IncidentReportRepository repository;
  private final FeedbackRegistrationRules rules;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  public RegisterIncidentReportCommandHandler(IncidentReportRepository repository, FeedbackRegistrationRules rules,
                                              ApplicationEventPublisher events, Clock clock) {
    this.repository = repository;
    this.rules = rules;
    this.events = events;
    this.clock = clock;
  }

  @Transactional
  public Result handle(RegisterIncidentReportCommand command) {
    IncidentReport submitted = new IncidentReport(command.id(), command.navigationSessionId(), command.siteId(),
      command.floorId(), command.nodeReference(), command.category(), command.x(), command.y(), command.comment(),
      clock.instant());
    Optional<IncidentReport> stored = repository.findById(submitted.id());
    if (stored.isPresent()) return repeated(stored.get(), submitted);
    rules.check(submitted);
    if (!repository.add(submitted)) {
      // A simultaneous submission won.
      return repeated(repository.findById(submitted.id()).orElseThrow(FeedbackConflictException::new), submitted);
    }
    events.publishEvent(submitted.toEvent());
    return new Result(submitted, true);
  }

  private Result repeated(IncidentReport stored, IncidentReport submitted) {
    if (!stored.sameSubmission(submitted)) throw new FeedbackConflictException();
    events.publishEvent(stored.toEvent());
    return new Result(stored, false);
  }

  /** @param created {@code false} if it was already registered */
  public record Result(IncidentReport value, boolean created) { }
}
