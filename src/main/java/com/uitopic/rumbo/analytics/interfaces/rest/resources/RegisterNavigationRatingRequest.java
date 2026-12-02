package com.uitopic.rumbo.analytics.interfaces.rest.resources;

import com.uitopic.rumbo.analytics.domain.model.commands.RegisterNavigationRatingCommand;
import com.uitopic.rumbo.analytics.domain.model.events.NavigationRatedEvent;
import com.uitopic.rumbo.analytics.domain.model.valueobjects.FeedbackComment;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/** Body of {@code POST /api/v1/analytics/navigation-ratings}. {@code score} is decimal so 4.5 is rejected, not cut. */
public record RegisterNavigationRatingRequest(
  @NotNull UUID id,
  @NotNull UUID navigationSessionId,
  @NotNull UUID siteId,
  @Size(max = 100) String destinationNodeReference,
  @NotNull @Min(NavigationRatedEvent.MIN_SCORE) @Max(NavigationRatedEvent.MAX_SCORE)
  @Digits(integer = 1, fraction = 0) @Schema(type = "integer", example = "5") BigDecimal score,
  @Size(max = FeedbackComment.MAX_LENGTH) String comment) {

  public RegisterNavigationRatingCommand toCommand() {
    return new RegisterNavigationRatingCommand(id, navigationSessionId, siteId, destinationNodeReference,
      score.intValueExact(), comment);
  }
}
