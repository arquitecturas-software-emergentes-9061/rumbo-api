package com.uitopic.rumbo.analytics.domain.repositories;

import com.uitopic.rumbo.analytics.domain.model.aggregates.IncidentReport;
import java.util.Optional;
import java.util.UUID;

/** Incident reports as the visitors sent them. They are never updated. */
public interface IncidentReportRepository {
  /** @return {@code false}, without changing anything, if the id exists */
  boolean add(IncidentReport report);

  Optional<IncidentReport> findById(UUID id);
}
