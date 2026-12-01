package com.uitopic.rumbo.navigation.domain.model.aggregates;

import com.uitopic.rumbo.navigation.domain.model.valueobjects.SurveySignal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** One capture at a surveyed node of a specific published map. */
public record SignalSurvey(UUID id, UUID siteId, UUID modelVersionId, UUID floorId, UUID nodeId,
                           Instant capturedAt, boolean active, List<Calibration> signals) {
  public SignalSurvey {
    Objects.requireNonNull(id);
    Objects.requireNonNull(siteId);
    Objects.requireNonNull(modelVersionId);
    Objects.requireNonNull(floorId);
    Objects.requireNonNull(nodeId);
    Objects.requireNonNull(capturedAt);
    signals = List.copyOf(signals);
    if (signals.size() < 2 || signals.size() > 200 ||
        signals.stream().map(c -> c.signal().identity()).distinct().count() != signals.size())
      throw new IllegalArgumentException("A survey needs between 2 and 200 distinct beacons");
  }

  public record Calibration(UUID beaconId, long calibrationRevision, SurveySignal signal) {
    public Calibration {
      Objects.requireNonNull(beaconId);
      Objects.requireNonNull(signal);
    }
  }
}
