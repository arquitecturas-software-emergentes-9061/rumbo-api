package com.uitopic.rumbo.planning.interfaces.rest;

import com.uitopic.rumbo.planning.application.internal.queryservices.PublishedPlanPreviewQueryService;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("postgres")
public class PublishedPlanPreviewController {
  private final PublishedPlanPreviewQueryService previews;

  public PublishedPlanPreviewController(PublishedPlanPreviewQueryService previews) { this.previews = previews; }

  @GetMapping(value = "/api/v1/sites/{siteId}/published-map/{modelVersionId}/plans/{planVersionId}/preview",
      produces = MediaType.IMAGE_PNG_VALUE)
  @PreAuthorize("((hasRole('PATIENT') or isAnonymous()) and @visitorSites.canVisit(#siteId)) or (hasRole('CLINIC_ADMIN') and @siteOwnerGuard.isOwner(authentication, #siteId))")
  public ResponseEntity<byte[]> preview(@PathVariable UUID siteId, @PathVariable UUID modelVersionId,
      @PathVariable UUID planVersionId) {
    return previews.preview(siteId, modelVersionId, planVersionId)
        .map(bytes -> ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .header("X-Content-Type-Options", "nosniff").contentType(MediaType.IMAGE_PNG).body(bytes))
        .orElseGet(() -> ResponseEntity.notFound().build());
  }
}
