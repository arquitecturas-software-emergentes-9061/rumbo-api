package com.uitopic.rumbo.analytics.infrastructure.acl;

import com.uitopic.rumbo.analytics.application.ports.PublishedSiteMap;
import com.uitopic.rumbo.planning.interfaces.acl.PlanningPublishedMapFacade;
import com.uitopic.rumbo.planning.interfaces.acl.PlanningPublishedMapFacade.NodeData;
import com.uitopic.rumbo.planning.interfaces.acl.PlanningPublishedMapFacade.PlanData;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Reads the published map of a site through the public contract of Planning. */
@Component
@Profile("postgres")
public class PlanningPublishedSiteMap implements PublishedSiteMap {
  private final PlanningPublishedMapFacade planning;

  public PlanningPublishedSiteMap(PlanningPublishedMapFacade planning) {
    this.planning = planning;
  }

  @Override
  public Optional<SiteMap> of(UUID siteId) {
    return planning.findCurrentBySite(siteId).map(map -> new SiteMap(
      map.plans().stream().collect(Collectors.toMap(PlanData::floorId,
        plan -> new Plan(plan.widthUnits(), plan.heightUnits()))),
      map.nodes().stream().collect(Collectors.toMap(node -> node.id().toString(), NodeData::floorId))));
  }
}
