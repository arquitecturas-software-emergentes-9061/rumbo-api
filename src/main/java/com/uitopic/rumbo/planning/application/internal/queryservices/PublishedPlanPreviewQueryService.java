package com.uitopic.rumbo.planning.application.internal.queryservices;

import com.uitopic.rumbo.planning.application.ports.PublishedPlanPreviewRenderer;
import com.uitopic.rumbo.planning.domain.repositories.FloorPlanVersionRepository;
import com.uitopic.rumbo.planning.domain.repositories.PublishedMapRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("postgres")
public class PublishedPlanPreviewQueryService {
  private final PublishedMapRepository maps;
  private final FloorPlanVersionRepository plans;
  private final PublishedPlanPreviewRenderer renderer;

  public PublishedPlanPreviewQueryService(PublishedMapRepository maps, FloorPlanVersionRepository plans,
      PublishedPlanPreviewRenderer renderer) {
    this.maps = maps;
    this.plans = plans;
    this.renderer = renderer;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Optional<byte[]> preview(UUID siteId, UUID modelVersionId, UUID planVersionId) {
    return maps.findBySite(siteId).filter(map -> map.modelVersionId().equals(modelVersionId))
        .flatMap(map -> map.plans().stream().filter(plan -> plan.planVersionId().equals(planVersionId)).findFirst())
        .flatMap(plan -> plans.findOriginal(siteId, plan.floorId(), planVersionId))
        .flatMap(renderer::png);
  }
}
