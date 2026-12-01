package com.uitopic.rumbo.analytics.domain.repositories;

import com.uitopic.rumbo.analytics.domain.model.aggregates.NavigationRating;
import java.util.Optional;
import java.util.UUID;

/** Ratings as the visitors sent them. They are never updated. */
public interface NavigationRatingRepository {
  /** @return {@code false}, without changing anything, if the id exists or its session was already rated */
  boolean add(NavigationRating rating);

  Optional<NavigationRating> findById(UUID id);
}
