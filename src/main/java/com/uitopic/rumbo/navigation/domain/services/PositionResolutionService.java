package com.uitopic.rumbo.navigation.domain.services;

import com.uitopic.rumbo.navigation.domain.model.aggregates.SignalSurvey;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.BeaconIdentity;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.SurveySignal;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Matches measured fingerprints using the existing freshness, distance and ambiguity rules. */
public final class PositionResolutionService {
  public record Observation(BeaconIdentity identity, double rssiDbm, Instant timestampUtc) {}
  public record Match(UUID nodeId, double error, Instant observedAt) {}

  public Match resolve(List<SignalSurvey> surveys, Set<BeaconIdentity> registered,
                       List<Observation> observations, Instant now) {
    var measured = surveys.stream().flatMap(survey -> survey.signals().stream())
        .map(capture -> capture.signal().identity()).collect(Collectors.toSet());
    Map<BeaconIdentity, Observation> live = new HashMap<>();
    for (var signal : observations) {
      if (!registered.contains(signal.identity()) || !measured.contains(signal.identity()) ||
          signal.timestampUtc() == null || !SurveySignal.validRssi(signal.rssiDbm()) ||
          signal.timestampUtc().isBefore(now.minusSeconds(12)) || signal.timestampUtc().isAfter(now.plusSeconds(2))) continue;
      live.merge(signal.identity(), signal, (a, b) -> a.timestampUtc().isAfter(b.timestampUtc()) ? a : b);
    }
    if (live.size() < 2) return null;
    var newest = live.values().stream().map(Observation::timestampUtc).max(Comparator.naturalOrder()).orElseThrow();
    live.values().removeIf(signal -> signal.timestampUtc().isBefore(newest.minusSeconds(2)));

    // Compare distinct nodes, even if an administrator has collected several captures for one node.
    Map<UUID, Match> bestByNode = new HashMap<>();
    for (var survey : surveys) {
      var match = score(survey, live);
      if (match != null) bestByNode.merge(match.nodeId(), match, (a, b) -> a.error() <= b.error() ? a : b);
    }
    var ranked = bestByNode.values().stream().sorted(Comparator.comparingDouble(Match::error)).toList();
    if (ranked.size() < 2 || ranked.getFirst().error() > 6 ||
        ranked.get(1).error() - ranked.getFirst().error() < 3) return null;
    return ranked.getFirst();
  }

  private static Match score(SignalSurvey survey, Map<BeaconIdentity, Observation> live) {
    double error = 0;
    int shared = 0;
    Instant time = Instant.MIN;
    for (var calibration : survey.signals()) {
      var baseline = calibration.signal();
      var observed = live.get(baseline.identity());
      if (observed == null) {
        error += 15;
      } else {
        shared++;
        error += Math.abs(baseline.rssiDbm() - observed.rssiDbm());
        if (observed.timestampUtc().isAfter(time)) time = observed.timestampUtc();
      }
    }
    if (shared < 2 || shared * 4 < survey.signals().size() * 3) return null;
    int unexpected = live.size() - shared;
    return new Match(survey.nodeId(), (error + 15 * unexpected) / (survey.signals().size() + unexpected), time);
  }
}
