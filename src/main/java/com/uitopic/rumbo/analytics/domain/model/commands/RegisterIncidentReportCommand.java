package com.uitopic.rumbo.analytics.domain.model.commands;

import com.uitopic.rumbo.analytics.domain.model.valueobjects.IncidentCategory;
import java.util.UUID;

/** Incident report sent by the device. Its id is generated there, so a retry sends the same one. */
public record RegisterIncidentReportCommand(UUID id, UUID navigationSessionId, UUID siteId, UUID floorId,
                                            String nodeReference, IncidentCategory category, Double x, Double y,
                                            String comment) {
}
