package com.uitopic.rumbo.planning.interfaces.rest;

import com.uitopic.rumbo.planning.domain.services.IndoorMapQueryService;
import com.uitopic.rumbo.planning.domain.model.valueobjects.MapPublicationValidation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.http.CacheControl;
import com.uitopic.rumbo.shared.infrastructure.documentation.openapi.configuration.OpenApiConfiguration;
import com.uitopic.rumbo.planning.domain.model.commands.CreateDraftMapVersionCommand;
import com.uitopic.rumbo.planning.domain.model.commands.PublishMapVersionCommand;
import com.uitopic.rumbo.planning.domain.services.IndoorMapCommandService;
import com.uitopic.rumbo.planning.interfaces.rest.resources.CreateFirstDraftResource;
import com.uitopic.rumbo.planning.interfaces.rest.resources.CreateMapVersionResource;
import com.uitopic.rumbo.planning.interfaces.rest.resources.DraftGraphResource;
import com.uitopic.rumbo.planning.interfaces.rest.resources.MapVersionResource;
import com.uitopic.rumbo.planning.interfaces.rest.resources.MapVersionStatusPatchResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST entry point for publishing Planning map versions. */
@RestController
@PreAuthorize("hasRole('CLINIC_ADMIN') and @siteOwnerGuard.isOwner(authentication, #siteId)")
@SecurityRequirement(name = OpenApiConfiguration.BEARER_AUTH)
@Tag(name = "Indoor maps")
@Profile("postgres")
@ConditionalOnProperty(name = "rumbo.planning.publication.enabled", havingValue = "true")
@RequestMapping("/api/v1/sites/{siteId}/maps")
public class IndoorMapsController {
  private final IndoorMapCommandService commands;
  private final IndoorMapQueryService queries;

  public IndoorMapsController(IndoorMapCommandService commands,
      IndoorMapQueryService queries) {
    this.commands = commands;
    this.queries = queries;
  }

  /** Starts a site's first draft from its stored floor plans, so a new site can be edited and saved. */
  @Operation(summary = "Create the first draft of a site that has no indoor map",
      description = "Dimensions and confirmed scale come from the stored floor-plan versions. The draft starts "
          + "without nodes; replace its graph afterwards with the returned ETag.")
  @ApiResponses({
      @ApiResponse(responseCode = "201", description = "Draft created; Location points to its graph"),
      @ApiResponse(responseCode = "400", description = "Missing, duplicated or malformed plans"),
      @ApiResponse(responseCode = "404", description = "A floor-plan version does not belong to the site or floor"),
      @ApiResponse(responseCode = "409", description = "The site already has a draft or an indoor map")
  })
  @PostMapping("/draft")
  public ResponseEntity<DraftGraphResource> createFirstDraft(
      @PathVariable UUID siteId, @Valid @RequestBody CreateFirstDraftResource request) {
    var draft = commands.handle(request.toCommand(siteId));
    URI graphLocation = URI.create("/api/v1/sites/" + siteId + "/maps/" + draft.id()
        + "/versions/" + draft.modelVersionId() + "/graph");
    return ResponseEntity.created(graphLocation)
        .eTag("\"rev-" + draft.editRevision() + "\"")
        .body(DraftGraphResource.from(draft));
  }

  /** Creates an editable copy of the current published map without changing its visibility. */
  @Operation(summary = "Create a draft from the current published map version")
  @ApiResponses({
      @ApiResponse(responseCode = "201", description = "Draft created; Location points to its graph"),
      @ApiResponse(responseCode = "400", description = "Malformed or missing source version ID"),
      @ApiResponse(responseCode = "404", description = "Site, map, or published version not found"),
      @ApiResponse(responseCode = "409", description = "Draft already exists or source version changed"),
      @ApiResponse(responseCode = "422", description = "Published source contains invalid graph data")
  })
  @PostMapping("/{mapId}/versions")
  public ResponseEntity<DraftGraphResource> createDraft(
      @PathVariable UUID siteId, @PathVariable UUID mapId,
      @Valid @RequestBody CreateMapVersionResource request) {
    var draft = commands.handle(new CreateDraftMapVersionCommand(
        siteId, mapId, request.sourceVersionId()));
    URI graphLocation = URI.create("/api/v1/sites/" + siteId + "/maps/" + mapId
        + "/versions/" + draft.modelVersionId() + "/graph");
    return ResponseEntity.created(graphLocation)
        .eTag("\"rev-" + draft.editRevision() + "\"")
        .body(DraftGraphResource.from(draft));
  }

  /** A GET assessment never mutates, archives, or publishes a version. */
  @GetMapping("/{mapId}/versions/{versionId}/validation")
  @Operation(summary = "Validate a saved draft without publishing",
      description = "Requires the draft ETag in If-Match. Checks graph, geometry, scales and active beacon placement. "
          + "A valid result describes only this snapshot; publishing always checks again.")
  @ApiResponses({
      @ApiResponse(responseCode = "200", description = "Assessment with valid flag and locatable issues; no state changes"),
      @ApiResponse(responseCode = "400", description = "Malformed If-Match"),
      @ApiResponse(responseCode = "403", description = "Administrator does not own the site"),
      @ApiResponse(responseCode = "404", description = "Draft not found in this site"),
      @ApiResponse(responseCode = "412", description = "Draft revision changed"),
      @ApiResponse(responseCode = "422", description = "Stored graph contains invalid elements"),
      @ApiResponse(responseCode = "428", description = "If-Match is required")
  })
  public ResponseEntity<MapPublicationValidation> validateDraft(
      @PathVariable UUID siteId, @PathVariable UUID mapId, @PathVariable UUID versionId,
      @RequestHeader(value = "If-Match", required = false) String ifMatch) {
    var result = queries.validateDraft(siteId, mapId, versionId, IndoorMapGraphController.expectedRevision(ifMatch));
    return ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .eTag("\"rev-" + result.editRevision() + "\"").body(result);
  }

  /** Validates and publishes a draft version, returning its new state. */
  @Operation(summary = "Publish an indoor map version", description = "Validates the graph and active beacon placement. "
      + "Optional If-Match uses the draft ETag to reject a revision changed since review with 412.")
  @PatchMapping(value = "/{mapId}/versions/{versionId}", consumes = "application/merge-patch+json")
  public ResponseEntity<MapVersionResource> publish(
      @PathVariable UUID siteId, @PathVariable UUID mapId, @PathVariable UUID versionId,
      @RequestHeader(value = "If-Match", required = false) String ifMatch,
      @Valid @RequestBody MapVersionStatusPatchResource patch) {
    var map = commands.handle(new PublishMapVersionCommand(siteId, mapId, versionId,
        ifMatch == null ? null : IndoorMapGraphController.expectedRevision(ifMatch)));
    return ResponseEntity.ok(new MapVersionResource(map.siteId(), map.id(), map.modelVersionId(), map.status()));
  }
}
