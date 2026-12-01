package com.uitopic.rumbo.navigation.infrastructure.persistence.jpa.entities;

import com.uitopic.rumbo.navigation.domain.model.aggregates.SignalSurvey;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.BeaconIdentity;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.SurveySignal;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "navigation_signal_surveys")
public class SignalSurveyJpaEntity {
  @Id private UUID id;
  @Column(nullable = false) private UUID siteId;
  @Column(nullable = false) private UUID modelVersionId;
  @Column(nullable = false) private UUID floorId;
  @Column(nullable = false) private UUID nodeId;
  @Column(nullable = false) private Instant capturedAt;
  @Column(nullable = false) private boolean active;
  @ElementCollection
  @CollectionTable(name = "navigation_survey_signals", joinColumns = @JoinColumn(name = "survey_id"))
  private List<Signal> signals = new ArrayList<>();

  protected SignalSurveyJpaEntity() {}

  public SignalSurveyJpaEntity(SignalSurvey survey) {
    id = survey.id();
    siteId = survey.siteId();
    modelVersionId = survey.modelVersionId();
    floorId = survey.floorId();
    nodeId = survey.nodeId();
    capturedAt = survey.capturedAt();
    active = survey.active();
    survey.signals().forEach(signal -> signals.add(new Signal(signal)));
  }

  public SignalSurvey toDomain() {
    return new SignalSurvey(id, siteId, modelVersionId, floorId, nodeId, capturedAt, active,
        signals.stream().map(Signal::toDomain).toList());
  }

  @Embeddable
  public static class Signal {
    @Column(nullable = false) private UUID beaconId;
    @Column(nullable = false) private long calibrationRevision;
    @Column(nullable = false) private UUID proximityUuid;
    @Column(nullable = false) private int major;
    @Column(nullable = false) private int minor;
    @Column(nullable = false) private double rssiDbm;
    @Column(nullable = false) private int sampleCount;
    @Column(nullable = false) private double dispersionDb;

    protected Signal() {}

    Signal(SignalSurvey.Calibration value) {
      beaconId = value.beaconId();
      calibrationRevision = value.calibrationRevision();
      var signal = value.signal();
      proximityUuid = signal.identity().uuid();
      major = signal.identity().major();
      minor = signal.identity().minor();
      rssiDbm = signal.rssiDbm();
      sampleCount = signal.sampleCount();
      dispersionDb = signal.dispersionDb();
    }

    SignalSurvey.Calibration toDomain() {
      return new SignalSurvey.Calibration(beaconId, calibrationRevision,
          new SurveySignal(new BeaconIdentity(proximityUuid, major, minor), rssiDbm, sampleCount, dispersionDb));
    }
  }
}
