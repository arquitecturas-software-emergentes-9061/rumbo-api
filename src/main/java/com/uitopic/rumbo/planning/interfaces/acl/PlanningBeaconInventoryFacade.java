package com.uitopic.rumbo.planning.interfaces.acl;

import java.util.List;
import java.util.UUID;

/** Active registered references, separate from the published graph. */
public interface PlanningBeaconInventoryFacade {
  List<BeaconData> findActiveBySite(UUID siteId);

  record BeaconData(UUID id, UUID siteId, UUID floorId, UUID uuid, int major, int minor,
                    double x, double y, Integer txPowerDbm, long calibrationRevision) {}
}
