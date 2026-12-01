package com.uitopic.rumbo.navigation.domain.model.valueobjects;

import java.util.Objects;

public record SurveySignal(BeaconIdentity identity, double rssiDbm, int sampleCount, double dispersionDb) {
  public SurveySignal {
    Objects.requireNonNull(identity, "Beacon identity is required");
    if (!validRssi(rssiDbm) || sampleCount < 3 || !Double.isFinite(dispersionDb) ||
        dispersionDb < 0 || dispersionDb > 6) {
      throw new IllegalArgumentException("Each signal needs at least three valid readings and no more than 6 dB dispersion");
    }
  }

  public static boolean validRssi(double value) { return Double.isFinite(value) && value >= -127 && value < 0; }
}
