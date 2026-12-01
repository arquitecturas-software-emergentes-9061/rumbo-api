package com.uitopic.rumbo.navigation.infrastructure.acl;

import com.uitopic.rumbo.navigation.domain.model.valueobjects.BeaconIdentity;
import com.uitopic.rumbo.navigation.domain.repositories.BeaconInventoryRepository;
import com.uitopic.rumbo.planning.interfaces.acl.PlanningBeaconInventoryFacade;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

@Repository
@Profile("postgres")
public class PlanningBeaconInventoryRepository implements BeaconInventoryRepository {
  private final PlanningBeaconInventoryFacade planning;

  public PlanningBeaconInventoryRepository(PlanningBeaconInventoryFacade planning) { this.planning = planning; }

  @Override
  public List<Reference> findActiveBySite(UUID siteId) {
    return planning.findActiveBySite(siteId).stream()
        .map(b -> new Reference(b.id(), b.siteId(), b.floorId(), new BeaconIdentity(b.uuid(), b.major(), b.minor()),
            b.x(), b.y(), b.txPowerDbm(), b.calibrationRevision())).toList();
  }
}
