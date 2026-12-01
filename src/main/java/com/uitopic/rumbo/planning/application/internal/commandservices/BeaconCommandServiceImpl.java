package com.uitopic.rumbo.planning.application.internal.commandservices;

import com.uitopic.rumbo.planning.application.internal.exceptions.InvalidBeaconAnchorException;
import com.uitopic.rumbo.planning.application.internal.exceptions.PlanningSiteNotFoundException;
import com.uitopic.rumbo.planning.domain.model.commands.SaveBeaconCommand;
import com.uitopic.rumbo.planning.domain.model.entities.Beacon;
import com.uitopic.rumbo.planning.domain.model.events.BeaconCalibrationChangedEvent;
import com.uitopic.rumbo.planning.domain.repositories.BeaconRepository;
import com.uitopic.rumbo.planning.domain.repositories.PlanSpatialReferenceRepository;
import com.uitopic.rumbo.planning.domain.repositories.SiteRepository;
import com.uitopic.rumbo.planning.domain.services.BeaconCommandService;
import com.uitopic.rumbo.subscriptions.interfaces.acl.QuotaResource;
import java.util.UUID;
import java.util.Objects;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Enforces site ownership and plan geometry before changing beacon inventory. */
@Service
public class BeaconCommandServiceImpl implements BeaconCommandService {
  private final SiteRepository sites;
  private final PlanSpatialReferenceRepository plans;
  private final BeaconRepository beacons;
  private final ApplicationEventPublisher events;

  private final PlanningQuotaGuard quotas;

  public BeaconCommandServiceImpl(SiteRepository sites, PlanSpatialReferenceRepository plans,
                                  BeaconRepository beacons, PlanningQuotaGuard quotas,
                                  ApplicationEventPublisher events) {
    this.quotas = quotas;
    this.sites = sites;
    this.plans = plans;
    this.beacons = beacons;
    this.events = events;
  }

  @Override
  @Transactional
  public Beacon register(UUID ownerUserId, UUID siteId, SaveBeaconCommand command) {
    requireOwner(ownerUserId, siteId);
    boolean placed = command.x() != null;
    Beacon beacon = build(UUID.randomUUID(), siteId, command, placed);
    requireAnchor(beacon);
    quotas.check(ownerUserId, QuotaResource.BEACON);
    return beacons.create(beacon);
  }

  @Override
  @Transactional
  public Beacon update(UUID ownerUserId, UUID siteId, UUID beaconId, SaveBeaconCommand command) {
    requireOwner(ownerUserId, siteId);
    if (beaconId == null) throw new PlanningSiteNotFoundException();
    Beacon current = beacons.findBySiteAndId(siteId, beaconId)
        .orElseThrow(PlanningSiteNotFoundException::new);
    Beacon updated = build(beaconId, siteId, command, current.active() && command.x() != null,
        current.identifier());
    requireAnchor(updated);
    if (!beacons.update(updated)) throw new PlanningSiteNotFoundException();
    if (!current.floorId().equals(updated.floorId()) || current.active() != updated.active() ||
        !Objects.equals(current.x(), updated.x()) || !Objects.equals(current.y(), updated.y()) ||
        !Objects.equals(current.proximityUuid(), updated.proximityUuid()) ||
        !Objects.equals(current.major(), updated.major()) || !Objects.equals(current.minor(), updated.minor()) ||
        !Objects.equals(current.txPowerDbm(), updated.txPowerDbm())) {
      events.publishEvent(new BeaconCalibrationChangedEvent(siteId, beaconId));
    }
    return updated;
  }

  @Override
  @Transactional
  public Beacon setActive(UUID ownerUserId, UUID siteId, UUID beaconId, boolean active) {
    requireOwner(ownerUserId, siteId);
    Beacon current = beaconId == null ? null : beacons.findBySiteAndId(siteId, beaconId).orElse(null);
    if (current == null) throw new PlanningSiteNotFoundException();
    if (active && !current.placed()) {
      throw new IllegalArgumentException("An unplaced beacon cannot be active");
    }
    if (active) requireAnchor(current);
    if (!beacons.updateActive(siteId, beaconId, active)) throw new PlanningSiteNotFoundException();
    if (current.active() != active) events.publishEvent(new BeaconCalibrationChangedEvent(siteId, beaconId));
    return beacons.findBySiteAndId(siteId, beaconId).orElseThrow(PlanningSiteNotFoundException::new);
  }

  private static Beacon build(UUID id, UUID siteId, SaveBeaconCommand command, boolean active) {
    return build(id, siteId, command, active, null);
  }

  private static Beacon build(UUID id, UUID siteId, SaveBeaconCommand command, boolean active,
                              String existingIdentifier) {
    String identifier = command.identifier() != null && !command.identifier().isBlank()
        ? command.identifier()
        : Beacon.deriveIdentifier(command.proximityUuid(), command.major(), command.minor());
    if (identifier == null) identifier = existingIdentifier;
    return new Beacon(id, siteId, command.floorId(), identifier, command.x(), command.y(), active,
        command.name(), command.proximityUuid(), command.major(), command.minor(),
        command.txPowerDbm());
  }

  private void requireAnchor(Beacon beacon) {
    if (beacon.placed() && !plans.containsPoint(beacon.siteId(), beacon.floorId(), beacon.x(), beacon.y())) {
      throw new InvalidBeaconAnchorException();
    }
  }

  private void requireOwner(UUID ownerUserId, UUID siteId) {
    if (ownerUserId == null) throw new IllegalArgumentException("Authenticated user required");
    if (!sites.isOwnedBy(siteId, ownerUserId)) throw new PlanningSiteNotFoundException();
  }
}
