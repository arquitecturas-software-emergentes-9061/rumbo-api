package com.uitopic.rumbo.analytics.interfaces.rest.resources;

import com.uitopic.rumbo.analytics.domain.model.commands.RegisterIncidentReportCommand;
import com.uitopic.rumbo.analytics.domain.model.valueobjects.FeedbackComment;
import com.uitopic.rumbo.analytics.domain.model.valueobjects.IncidentCategory;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Body of {@code POST /api/v1/analytics/incident-reports}. */
public record RegisterIncidentReportRequest(
  @NotNull UUID id,
  @NotNull UUID siteId,
  @NotNull IncidentCategory category,
  UUID navigationSessionId,
  UUID floorId,
  @Size(max = 100) String nodeReference,
  Double x,
  Double y,
  @Size(max = FeedbackComment.MAX_LENGTH) String comment) {

  public RegisterIncidentReportCommand toCommand() {
    return new RegisterIncidentReportCommand(id, navigationSessionId, siteId, floorId, nodeReference, category, x, y,
      comment);
  }
}
