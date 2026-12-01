package com.uitopic.rumbo.navigation.application.internal.queryservices;

import com.uitopic.rumbo.navigation.domain.model.valueobjects.BeaconIdentity;
import com.uitopic.rumbo.navigation.domain.repositories.SignalSurveyRepository;
import com.uitopic.rumbo.navigation.domain.services.PositionResolutionService;
import com.uitopic.rumbo.navigation.domain.services.PublishedSpatialGraphQueryService;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("postgres")
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class BlePositionQueryService {
  private final PublishedSpatialGraphQueryService graphs;
  private final PublishedBeaconInventory beacons;
  private final SignalSurveyRepository surveys;
  private final PositionResolutionService resolver = new PositionResolutionService();

  public BlePositionQueryService(PublishedSpatialGraphQueryService graphs, PublishedBeaconInventory beacons,
      SignalSurveyRepository surveys) {
    this.graphs = graphs;
    this.beacons = beacons;
    this.surveys = surveys;
  }

  public Set<BeaconIdentity> beacons(UUID siteId) {
    return graphs.findCurrentBySite(siteId).map(graph -> beacons.active(graph).keySet()).orElseGet(Set::of);
  }

  public Fix resolve(UUID siteId, List<Observation> observations, Instant now) {
    if (observations == null || observations.size() > 200) return null;
    var graph = graphs.findCurrentBySite(siteId).orElse(null);
    if (graph == null) return null;
    var inventory = beacons.active(graph);
    var candidates = surveys.findActive(siteId, graph.modelVersionId()).stream()
        .filter(survey -> beacons.compatible(survey, graph, inventory)).toList();
    var readings = observations.stream().filter(Objects::nonNull).map(Observation::toDomain)
        .filter(Objects::nonNull).toList();
    var best = resolver.resolve(candidates, inventory.keySet(), readings, now);
    if (best == null) return null;
    var node = graph.nodes().stream().filter(n -> n.id().equals(best.nodeId())).findFirst().orElseThrow();
    var plan = graph.plans().stream().filter(p -> p.floorId().equals(node.floorId()) &&
        p.planVersionId().equals(node.planVersionId())).findFirst().orElse(null);
    if (plan == null || !Double.isFinite(plan.metersPerUnit()) || plan.metersPerUnit() <= 0) return null;
    return new Fix(graph.siteId(), graph.modelVersionId(), node.floorId(), node.planVersionId(), node.id(),
        node.x(), node.y(), plan.metersPerUnit(), best.observedAt(), true);
  }

  public record Observation(UUID uuid, int major, int minor, double rssiDbm, Instant timestampUtc) {
    PositionResolutionService.Observation toDomain() {
      if (uuid == null || major < 0 || major > 65535 || minor < 0 || minor > 65535) return null;
      return new PositionResolutionService.Observation(new BeaconIdentity(uuid, major, minor), rssiDbm, timestampUtc);
    }
  }

  public record Fix(UUID siteId, UUID modelVersionId, UUID floorId, UUID planVersionId, UUID nodeId,
                    double x, double y, double metersPerUnit, Instant observedAt, boolean reliable) {}
}
