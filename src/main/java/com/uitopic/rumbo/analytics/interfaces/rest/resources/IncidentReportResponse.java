package com.uitopic.rumbo.analytics.interfaces.rest.resources;

import com.uitopic.rumbo.analytics.domain.model.aggregates.IncidentReport;
import com.uitopic.rumbo.analytics.domain.model.valueobjects.IncidentCategory;
import java.time.Instant;
import java.util.UUID;

public record IncidentReportResponse(UUID id, UUID navigationSessionId, UUID siteId, UUID floorId,
                                     String nodeReference, IncidentCategory category, Double x, Double y,
                                     String comment, Instant reportedAt) {
  public static IncidentReportResponse from(IncidentReport report) {
    return new IncidentReportResponse(report.id(), report.navigationSessionId(), report.siteId(), report.floorId(),
      report.nodeReference(), report.category(), report.x(), report.y(), report.comment(), report.reportedAt());
  }
}
