package com.uitopic.rumbo.analytics.domain.model.commands;

import java.util.UUID;

/** Rating sent by the device. Its id is generated there, so a retry sends the same one. */
public record RegisterNavigationRatingCommand(UUID id, UUID navigationSessionId, UUID siteId,
                                              String destinationNodeReference, int score, String comment) {
}
