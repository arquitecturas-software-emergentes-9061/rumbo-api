package com.uitopic.rumbo.planning.application.acl;

import com.uitopic.rumbo.planning.domain.repositories.BeaconRepository;
import com.uitopic.rumbo.planning.interfaces.acl.PlanningBeaconInventoryFacade;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("postgres")
public class PlanningBeaconInventoryFacadeImpl implements PlanningBeaconInventoryFacade {
  private final BeaconRepository beacons;

  public PlanningBeaconInventoryFacadeImpl(BeaconRepository beacons) { this.beacons = beacons; }

  @Override
  public List<BeaconData> findActiveBySite(UUID siteId) {
    return beacons.findBySite(siteId, null).stream()
        .filter(b -> b.active() && b.placed() && b.proximityUuid() != null && b.siteId().equals(siteId))
        .map(b -> new BeaconData(b.id(), b.siteId(), b.floorId(), b.proximityUuid(), b.major(), b.minor(),
            b.x(), b.y(), b.txPowerDbm(), b.calibrationRevision())).toList();
  }
}
