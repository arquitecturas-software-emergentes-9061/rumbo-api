package com.uitopic.rumbo.planning.domain.model.events;

import java.util.UUID;

/** A change in registered radio identity, placement, calibrated power or activation. */
public record BeaconCalibrationChangedEvent(UUID siteId, UUID beaconId) {}
