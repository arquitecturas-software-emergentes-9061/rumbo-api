package com.uitopic.rumbo.planning.application.internal.queryservices;

import com.uitopic.rumbo.planning.domain.repositories.BeaconRepository;
import com.uitopic.rumbo.planning.domain.model.valueobjects.MapPublicationValidation;
import com.uitopic.rumbo.planning.domain.exceptions.DraftGraphRevisionConflictException;
import com.uitopic.rumbo.planning.domain.services.BeaconPublicationValidator;
import java.util.ArrayList;
import com.uitopic.rumbo.planning.application.internal.exceptions.MapVersionNotFoundException;
import com.uitopic.rumbo.planning.domain.repositories.IndoorMapRepository;
import com.uitopic.rumbo.planning.domain.model.aggregates.IndoorMap;
import com.uitopic.rumbo.planning.domain.services.IndoorMapQueryService;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Resolves draft graph reads without exposing the persistence adapter to REST. */
@Service
@Profile("postgres")
public class IndoorMapQueryServiceImpl implements IndoorMapQueryService {
  private final IndoorMapRepository repository;
  private final BeaconRepository beacons;

  public IndoorMapQueryServiceImpl(IndoorMapRepository repository,
      BeaconRepository beacons) {
    this.repository = repository;
    this.beacons = beacons;
  }

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public IndoorMap getDraft(UUID siteId, UUID mapId, UUID modelVersionId) {
    IndoorMap map = repository.findDraft(mapId, modelVersionId)
        .orElseThrow(MapVersionNotFoundException::new);
    if (!map.siteId().equals(siteId)) throw new MapVersionNotFoundException();
    return map;
  }

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public MapPublicationValidation validateDraft(
      UUID siteId, UUID mapId, UUID versionId, long expectedRevision) {
    var map = getDraft(siteId, mapId, versionId);
    if (map.editRevision() != expectedRevision)
      throw new DraftGraphRevisionConflictException();
    var issues = new ArrayList<>(map.validateForPublication().issues());
    issues.addAll(BeaconPublicationValidator
        .validate(map, beacons.findBySite(siteId, null)).issues());
    return new MapPublicationValidation(
        siteId, mapId, versionId, map.editRevision(), issues.isEmpty(), issues);
  }

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public IndoorMap getSiteDraft(UUID siteId) {
    return repository.findDraftBySite(siteId).orElseThrow(MapVersionNotFoundException::new);
  }
}
