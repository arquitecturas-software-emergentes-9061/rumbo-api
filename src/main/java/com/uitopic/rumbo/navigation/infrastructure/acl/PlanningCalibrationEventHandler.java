package com.uitopic.rumbo.navigation.infrastructure.acl;

import com.uitopic.rumbo.navigation.domain.repositories.SignalSurveyRepository;
import com.uitopic.rumbo.planning.domain.model.events.BeaconCalibrationChangedEvent;
import com.uitopic.rumbo.planning.domain.model.events.MapVersionPublishedEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@Profile("postgres")
public class PlanningCalibrationEventHandler {
  private final SignalSurveyRepository surveys;

  public PlanningCalibrationEventHandler(SignalSurveyRepository surveys) { this.surveys = surveys; }

  @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
  public void on(MapVersionPublishedEvent event) {
    surveys.invalidatePreviousMaps(event.siteId(), event.modelVersionId());
  }

  @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
  public void on(BeaconCalibrationChangedEvent event) {
    surveys.invalidateBeacon(event.siteId(), event.beaconId());
  }
}
