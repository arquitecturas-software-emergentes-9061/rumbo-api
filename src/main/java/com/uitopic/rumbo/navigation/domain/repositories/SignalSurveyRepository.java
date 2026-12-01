package com.uitopic.rumbo.navigation.domain.repositories;

import com.uitopic.rumbo.navigation.domain.model.aggregates.SignalSurvey;
import java.util.List;
import java.util.UUID;

public interface SignalSurveyRepository {
  void save(SignalSurvey survey);
  List<SignalSurvey> findActive(UUID siteId, UUID modelVersionId);
  List<SignalSurvey> findBySite(UUID siteId);
  void invalidatePreviousMaps(UUID siteId, UUID modelVersionId);
  void invalidateBeacon(UUID siteId, UUID beaconId);
}
