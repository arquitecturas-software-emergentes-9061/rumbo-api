package com.uitopic.rumbo.navigation.application.internal.queryservices;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.uitopic.rumbo.navigation.application.internal.queryservices.BlePositionQueryService.*;
import com.uitopic.rumbo.navigation.domain.model.aggregates.SignalSurvey;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.BeaconIdentity;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.SurveySignal;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.PublishedSpatialGraph;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.PublishedSpatialGraph.*;
import com.uitopic.rumbo.navigation.domain.services.PublishedSpatialGraphQueryService;
import com.uitopic.rumbo.navigation.domain.repositories.BeaconInventoryRepository;
import com.uitopic.rumbo.navigation.domain.repositories.BeaconInventoryRepository.Reference;
import com.uitopic.rumbo.navigation.domain.repositories.SignalSurveyRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BlePositionQueryServiceTest {
  private final UUID site = UUID.randomUUID(), version = UUID.randomUUID(),
      floor = UUID.randomUUID(), plan = UUID.randomUUID(), first = UUID.randomUUID(),
      second = UUID.randomUUID(), beaconA = UUID.randomUUID(), beaconB = UUID.randomUUID();
  private final Instant now = Instant.parse("2026-11-25T12:00:00Z");
  private final PublishedSpatialGraphQueryService graphs = mock(PublishedSpatialGraphQueryService.class);
  private BlePositionQueryService service;

  private final BeaconInventoryRepository inventory = mock(BeaconInventoryRepository.class);
  private final SignalSurveyRepository surveys = mock(SignalSurveyRepository.class);

  @BeforeEach void configureSurvey() {
    when(graphs.findCurrentBySite(site)).thenReturn(Optional.of(graph(version)));
    when(inventory.findActiveBySite(site)).thenReturn(List.of(reference(beaconA, floor, 0), reference(beaconB, floor, 0)));
    when(surveys.findActive(site, version)).thenReturn(List.of(
        survey(first, -51, -82), survey(first, -51.5, -82), survey(second, -83, -52)));
    service = new BlePositionQueryService(graphs, new PublishedBeaconInventory(inventory), surveys);
  }

  @Test void returnsPublishedCoordinatesAndScaleForMeasuredReference() {
    var fix = service.resolve(site, signals(-50, -81, now), now);
    assertNotNull(fix);
    assertEquals(first, fix.nodeId());
    assertEquals(version, fix.modelVersionId());
    assertEquals(plan, fix.planVersionId());
    assertEquals(1, fix.x());
    assertEquals(.05, fix.metersPerUnit());
    assertEquals(now, fix.observedAt());
    assertEquals(2, service.beacons(site).size());
    assertEquals(second, service.resolve(site, signals(-82, -52, now), now).nodeId());
  }

  @Test void withholdsPositionWhenAmbiguousStaleOrUsingAnotherPublication() {
    assertNull(service.resolve(site, signals(-67, -67, now), now));
    assertNull(service.resolve(site, signals(-50, -81, now.minusSeconds(20)), now));
    assertNull(service.resolve(site, List.of(new Observation(beaconA, 1, 1, -51, now)), now));
    when(graphs.findCurrentBySite(site)).thenReturn(Optional.of(graph(UUID.randomUUID())));
    assertNull(service.resolve(site, signals(-50, -81, now), now));
    assertEquals(2, service.beacons(site).size());
  }

  @Test void ignoresChangedReferencesAndExcludesInvalidInventory() {
    var duplicate = UUID.randomUUID();
    when(inventory.findActiveBySite(site)).thenReturn(List.of(reference(beaconA, floor, 1),
        reference(beaconB, floor, 0), reference(duplicate, floor, 0), reference(duplicate, floor, 0),
        reference(UUID.randomUUID(), UUID.randomUUID(), 0),
        new Reference(UUID.randomUUID(), UUID.randomUUID(), floor, new BeaconIdentity(UUID.randomUUID(), 1, 1),
            1, 2, -59, 0)));
    assertEquals(2, service.beacons(site).size());
    assertNull(service.resolve(site, signals(-51, -82, now), now));
    assertTrue(service.beacons(UUID.randomUUID()).isEmpty());
  }

  private Reference reference(UUID beacon, UUID onFloor, long revision) {
    return new Reference(beacon, site, onFloor, new BeaconIdentity(beacon, 1, 1), 1, 2, -59, revision);
  }

  private SignalSurvey survey(UUID node, double a, double b) {
    return new SignalSurvey(UUID.randomUUID(), site, version, floor, node, now, true, List.of(
        new SignalSurvey.Calibration(beaconA, 0, new SurveySignal(new BeaconIdentity(beaconA, 1, 1), a, 10, 2)),
        new SignalSurvey.Calibration(beaconB, 0, new SurveySignal(new BeaconIdentity(beaconB, 1, 1), b, 10, 2))));
  }

  private List<Observation> signals(double a, double b, Instant observedAt) {
    return List.of(new Observation(beaconA, 1, 1, a, observedAt),
        new Observation(beaconB, 1, 1, b, observedAt));
  }

  private PublishedSpatialGraph graph(UUID modelVersion) {
    return new PublishedSpatialGraph(site, UUID.randomUUID(), modelVersion,
        List.of(new Plan(floor, plan, 100, 100, .05)),
        List.of(new Node(first, floor, plan, 1, 2, NodeRole.REFERENCE),
            new Node(second, floor, plan, 50, 2, NodeRole.REFERENCE)), List.of());
  }
}
