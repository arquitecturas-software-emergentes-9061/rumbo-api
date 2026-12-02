package com.uitopic.rumbo.navigation.interfaces.rest;

import com.uitopic.rumbo.planning.interfaces.acl.PlanningPublishedMapFacade;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("postgres")
@ConditionalOnProperty(name = "rumbo.navigation.directory.enabled", havingValue = "true")
public class VisitorDirectoryController {
  private final PlanningPublishedMapFacade maps;

  public VisitorDirectoryController(PlanningPublishedMapFacade maps) { this.maps = maps; }

  @GetMapping("/api/v1/navigation/sites/{siteId}/destinations")
  @PreAuthorize("((hasRole('PATIENT') or isAnonymous()) and @visitorSites.canVisit(#siteId)) or (hasRole('CLINIC_ADMIN') and @siteOwnerGuard.isOwner(authentication, #siteId))")
  public List<PlanningPublishedMapFacade.VisitorDestination> siteDestinations(@PathVariable UUID siteId) {
    return maps.visitorDirectory(siteId);
  }

}
