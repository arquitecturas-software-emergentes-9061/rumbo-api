package com.uitopic.rumbo.navigation.domain.repositories;

import com.uitopic.rumbo.navigation.domain.model.valueobjects.BeaconIdentity;
import java.util.List;
import java.util.UUID;

public interface BeaconInventoryRepository {
  List<Reference> findActiveBySite(UUID siteId);

  record Reference(UUID id, UUID siteId, UUID floorId, BeaconIdentity identity,
                   double x, double y, Integer txPowerDbm, long calibrationRevision) {}
}
