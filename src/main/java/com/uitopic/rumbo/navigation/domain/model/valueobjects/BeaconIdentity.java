package com.uitopic.rumbo.navigation.domain.model.valueobjects;

import java.util.UUID;

public record BeaconIdentity(UUID uuid, int major, int minor) {
  public BeaconIdentity {
    if (uuid == null || major < 0 || major > 65535 || minor < 0 || minor > 65535)
      throw new IllegalArgumentException("A complete iBeacon identity is required");
  }
}
