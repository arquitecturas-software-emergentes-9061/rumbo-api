package com.uitopic.rumbo.planning.domain.model.valueobjects;

import java.util.List;
import java.util.UUID;

/** Read-only assessment of one saved draft revision. Publication always revalidates it. */
public record MapPublicationValidation(UUID siteId, UUID mapId, UUID modelVersionId,
    long editRevision, boolean valid, List<GraphIssue> issues) {
  public MapPublicationValidation { issues = List.copyOf(issues); }
}
