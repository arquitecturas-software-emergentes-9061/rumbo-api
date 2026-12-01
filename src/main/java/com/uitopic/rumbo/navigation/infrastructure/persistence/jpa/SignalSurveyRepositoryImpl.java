package com.uitopic.rumbo.navigation.infrastructure.persistence.jpa;

import com.uitopic.rumbo.navigation.domain.model.aggregates.SignalSurvey;
import com.uitopic.rumbo.navigation.domain.repositories.SignalSurveyRepository;
import com.uitopic.rumbo.navigation.infrastructure.persistence.jpa.entities.SignalSurveyJpaEntity;
import com.uitopic.rumbo.navigation.infrastructure.persistence.jpa.repositories.SignalSurveyJpaRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

@Repository
@Profile("postgres")
public class SignalSurveyRepositoryImpl implements SignalSurveyRepository {
  private final SignalSurveyJpaRepository persistence;

  public SignalSurveyRepositoryImpl(SignalSurveyJpaRepository persistence) { this.persistence = persistence; }

  @Override public void save(SignalSurvey survey) { persistence.save(new SignalSurveyJpaEntity(survey)); }

  @Override public List<SignalSurvey> findActive(UUID siteId, UUID modelVersionId) {
    return persistence.findBySiteIdAndModelVersionIdAndActiveTrue(siteId, modelVersionId)
        .stream().map(SignalSurveyJpaEntity::toDomain).toList();
  }

  @Override public List<SignalSurvey> findBySite(UUID siteId) {
    return persistence.findBySiteIdOrderByCapturedAtDesc(siteId).stream().map(SignalSurveyJpaEntity::toDomain).toList();
  }

  @Override public void invalidatePreviousMaps(UUID siteId, UUID modelVersionId) {
    persistence.invalidatePreviousMaps(siteId, modelVersionId);
  }

  @Override public void invalidateBeacon(UUID siteId, UUID beaconId) {
    persistence.invalidateBeacon(siteId, beaconId);
  }
}
