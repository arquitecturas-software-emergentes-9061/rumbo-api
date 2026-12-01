package com.uitopic.rumbo.analytics.application.commandhandlers;

import com.uitopic.rumbo.analytics.domain.exceptions.FeedbackConflictException;
import com.uitopic.rumbo.analytics.domain.exceptions.SessionAlreadyRatedException;
import com.uitopic.rumbo.analytics.domain.model.aggregates.NavigationRating;
import com.uitopic.rumbo.analytics.domain.model.commands.RegisterNavigationRatingCommand;
import com.uitopic.rumbo.analytics.domain.repositories.NavigationRatingRepository;
import java.time.Clock;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registers the rating of a session and publishes its event in the same transaction, so the event reaches its listeners only if it was
 * stored (TS-31). Sending it again stores nothing, but publishes the event again: its listeners discard what they
 * already processed, so a retry also recovers a listener that failed.
 */
@Service
public class RegisterNavigationRatingCommandHandler {
  private final NavigationRatingRepository repository;
  private final FeedbackRegistrationRules rules;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  public RegisterNavigationRatingCommandHandler(NavigationRatingRepository repository, FeedbackRegistrationRules rules,
                                                ApplicationEventPublisher events, Clock clock) {
    this.repository = repository;
    this.rules = rules;
    this.events = events;
    this.clock = clock;
  }

  @Transactional
  public Result handle(RegisterNavigationRatingCommand command) {
    NavigationRating submitted = new NavigationRating(command.id(), command.navigationSessionId(), command.siteId(),
      command.destinationNodeReference(), command.score(), command.comment(), clock.instant());
    Optional<NavigationRating> stored = repository.findById(submitted.id());
    if (stored.isPresent()) return repeated(stored.get(), submitted);
    rules.check(submitted);
    if (!repository.add(submitted)) {
      // A simultaneous submission won.
      return repeated(repository.findById(submitted.id()).orElseThrow(SessionAlreadyRatedException::new), submitted);
    }
    events.publishEvent(submitted.toEvent());
    return new Result(submitted, true);
  }

  private Result repeated(NavigationRating stored, NavigationRating submitted) {
    if (!stored.sameSubmission(submitted)) throw new FeedbackConflictException();
    events.publishEvent(stored.toEvent());
    return new Result(stored, false);
  }

  /** @param created {@code false} if it was already registered */
  public record Result(NavigationRating value, boolean created) { }
}
