package com.uitopic.rumbo.navigation.infrastructure.persistence.jpa.repositories;

import com.uitopic.rumbo.navigation.infrastructure.persistence.jpa.entities.SignalSurveyJpaEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SignalSurveyJpaRepository extends JpaRepository<SignalSurveyJpaEntity, UUID> {
  @EntityGraph(attributePaths = "signals")
  List<SignalSurveyJpaEntity> findBySiteIdAndModelVersionIdAndActiveTrue(UUID siteId, UUID modelVersionId);

  @EntityGraph(attributePaths = "signals")
  List<SignalSurveyJpaEntity> findBySiteIdOrderByCapturedAtDesc(UUID siteId);

  @Modifying
  @Query("update SignalSurveyJpaEntity s set s.active = false where s.siteId = :site and s.modelVersionId <> :version and s.active = true")
  void invalidatePreviousMaps(@Param("site") UUID siteId, @Param("version") UUID modelVersionId);

  @Modifying
  @Query("""
      update SignalSurveyJpaEntity s set s.active = false where s.siteId = :site and s.active = true and s.id in
        (select captured.id from SignalSurveyJpaEntity captured join captured.signals signal
         where captured.siteId = :site and signal.beaconId = :beacon)
      """)
  void invalidateBeacon(@Param("site") UUID siteId, @Param("beacon") UUID beaconId);
}
