package com.uitopic.rumbo.analytics.interfaces.rest.resources;

import com.uitopic.rumbo.analytics.domain.model.aggregates.NavigationRating;
import java.time.Instant;
import java.util.UUID;

public record NavigationRatingResponse(UUID id, UUID navigationSessionId, UUID siteId, String destinationNodeReference,
                                       int score, String comment, Instant ratedAt) {
  public static NavigationRatingResponse from(NavigationRating rating) {
    return new NavigationRatingResponse(rating.id(), rating.navigationSessionId(), rating.siteId(),
      rating.destinationNodeReference(), rating.score(), rating.comment(), rating.ratedAt());
  }
}
