package com.uitopic.rumbo.navigation.application.internal;

import com.uitopic.rumbo.navigation.application.internal.queryservices.PublishedBeaconInventory;

import com.uitopic.rumbo.navigation.domain.model.aggregates.SignalSurvey;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.SurveySignal;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.BeaconIdentity;
import com.uitopic.rumbo.navigation.domain.repositories.BeaconInventoryRepository.Reference;
import com.uitopic.rumbo.navigation.domain.repositories.SignalSurveyRepository;
import com.uitopic.rumbo.navigation.domain.services.PublishedSpatialGraphQueryService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("postgres")
public class SignalSurveyService {
  private final PublishedSpatialGraphQueryService graphs;
  private final PublishedBeaconInventory beacons;
  private final SignalSurveyRepository surveys;
  private final Clock clock;

  public SignalSurveyService(PublishedSpatialGraphQueryService graphs, PublishedBeaconInventory beacons,
      SignalSurveyRepository surveys, Clock clock) {
    this.graphs = graphs;
    this.beacons = beacons;
    this.surveys = surveys;
    this.clock = clock;
  }

  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public SignalSurvey register(UUID siteId, UUID modelVersionId, UUID floorId, UUID nodeId,
                               Instant capturedAt, List<SurveySignal> signals) {
    var graph = graphs.findCurrentBySite(siteId).orElseThrow(MapChanged::new);
    if (!graph.modelVersionId().equals(modelVersionId)) throw new MapChanged();
    if (graph.nodes().stream().noneMatch(node -> node.id().equals(nodeId) && node.floorId().equals(floorId)))
      throw new IllegalArgumentException("The node does not belong to the selected published floor");
    if (capturedAt == null || capturedAt.isAfter(clock.instant().plusSeconds(2)))
      throw new IllegalArgumentException("Invalid capture timestamp");
    var inventory = beacons.active(graph);
    var calibrated = signals.stream().map(signal -> {
      var reference = inventory.get(signal.identity());
      if (reference == null) throw new IllegalArgumentException("The signal is not in the published site's active inventory");
      return new SignalSurvey.Calibration(reference.id(), reference.calibrationRevision(), signal);
    }).toList();
    var survey = new SignalSurvey(UUID.randomUUID(), siteId, modelVersionId, floorId, nodeId, capturedAt, true, calibrated);
    surveys.save(survey);
    return survey;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<SignalSurvey> history(UUID siteId) {
    var graph = graphs.findCurrentBySite(siteId).orElse(null);
    var inventory = graph == null ? Map.<BeaconIdentity, Reference>of() : beacons.active(graph);
    return surveys.findBySite(siteId).stream().map(survey -> new SignalSurvey(survey.id(), survey.siteId(),
        survey.modelVersionId(), survey.floorId(), survey.nodeId(), survey.capturedAt(),
        graph != null && beacons.compatible(survey, graph, inventory), survey.signals())).toList();
  }

  public static final class MapChanged extends RuntimeException {}
}
