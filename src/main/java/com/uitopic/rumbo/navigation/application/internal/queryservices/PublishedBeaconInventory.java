package com.uitopic.rumbo.navigation.application.internal.queryservices;

import com.uitopic.rumbo.navigation.domain.model.aggregates.SignalSurvey;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.BeaconIdentity;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.PublishedSpatialGraph;
import com.uitopic.rumbo.navigation.domain.repositories.BeaconInventoryRepository;
import com.uitopic.rumbo.navigation.domain.repositories.BeaconInventoryRepository.Reference;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("postgres")
public class PublishedBeaconInventory {
  private final BeaconInventoryRepository repository;

  public PublishedBeaconInventory(BeaconInventoryRepository repository) { this.repository = repository; }

  public Map<BeaconIdentity, Reference> active(PublishedSpatialGraph graph) {
    var groups = repository.findActiveBySite(graph.siteId()).stream()
        .filter(b -> graph.siteId().equals(b.siteId()) && b.id() != null && b.identity() != null)
        .collect(Collectors.groupingBy(Reference::identity));
    return groups.entrySet().stream()
        .filter(entry -> entry.getValue().size() == 1 && onPublishedFloor(entry.getValue().getFirst(), graph))
        .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> entry.getValue().getFirst()));
  }

  public boolean compatible(SignalSurvey survey, PublishedSpatialGraph graph, Map<BeaconIdentity, Reference> inventory) {
    return survey.active() && survey.siteId().equals(graph.siteId()) &&
        survey.modelVersionId().equals(graph.modelVersionId()) && graph.nodes().stream().anyMatch(
            node -> node.id().equals(survey.nodeId()) && node.floorId().equals(survey.floorId())) &&
        survey.signals().stream().allMatch(signal -> {
          var current = inventory.get(signal.signal().identity());
          return current != null && current.id().equals(signal.beaconId()) &&
              current.calibrationRevision() == signal.calibrationRevision();
        });
  }

  private static boolean onPublishedFloor(Reference b, PublishedSpatialGraph graph) {
    return Double.isFinite(b.x()) && Double.isFinite(b.y()) && b.x() >= 0 && b.y() >= 0 &&
        graph.plans().stream().anyMatch(p -> p.floorId().equals(b.floorId()) &&
            b.x() <= p.widthUnits() && b.y() <= p.heightUnits());
  }
}
