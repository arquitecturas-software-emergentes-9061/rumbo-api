package com.uitopic.rumbo.analytics.interfaces.rest;

import com.uitopic.rumbo.analytics.application.commandhandlers.RegisterIncidentReportCommandHandler;
import com.uitopic.rumbo.analytics.application.commandhandlers.RegisterNavigationRatingCommandHandler;
import com.uitopic.rumbo.analytics.application.queryhandlers.GetIncidentReportQueryHandler;
import com.uitopic.rumbo.analytics.domain.model.queries.FeedbackQueries.GetIncidentReportQuery;
import com.uitopic.rumbo.analytics.interfaces.rest.resources.IncidentReportResponse;
import com.uitopic.rumbo.analytics.interfaces.rest.resources.NavigationRatingResponse;
import com.uitopic.rumbo.analytics.interfaces.rest.resources.RegisterIncidentReportRequest;
import com.uitopic.rumbo.analytics.interfaces.rest.resources.RegisterNavigationRatingRequest;
import com.uitopic.rumbo.shared.infrastructure.documentation.openapi.configuration.OpenApiConfiguration;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Registration of the feedback of the visitors (TS-31). A visitor may send it for any published site; an administrator,
 * only for an own one. Only the administrator of the site reads a report with its comment.
 */
@RestController
@RequestMapping(value = "/api/v1/analytics", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Analytics", description = "Navigation telemetry and dashboard metrics")
@SecurityRequirement(name = OpenApiConfiguration.BEARER_AUTH)
public class NavigationFeedbackController {
  private static final String VISITOR_OR_SITE_ADMIN = "hasRole('PATIENT') or (hasRole('CLINIC_ADMIN') and "
    + "@siteOwnerGuard.isOwner(authentication, #request.siteId()))";

  private final RegisterNavigationRatingCommandHandler ratings;
  private final RegisterIncidentReportCommandHandler reports;
  private final GetIncidentReportQueryHandler report;

  public NavigationFeedbackController(RegisterNavigationRatingCommandHandler ratings,
                                      RegisterIncidentReportCommandHandler reports,
                                      GetIncidentReportQueryHandler report) {
    this.ratings = ratings;
    this.reports = reports;
    this.report = report;
  }

  @PostMapping(value = "/navigation-ratings", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(VISITOR_OR_SITE_ADMIN)
  @Operation(summary = "Rate a finished navigation session (TS-31)",
    description = "201 when it is registered, 200 when the same rating had already been registered.")
  public ResponseEntity<NavigationRatingResponse> rate(@Valid @RequestBody RegisterNavigationRatingRequest request) {
    var result = ratings.handle(request.toCommand());
    return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
      .body(NavigationRatingResponse.from(result.value()));
  }

  @PostMapping(value = "/incident-reports", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(VISITOR_OR_SITE_ADMIN)
  @Operation(summary = "Report a problem on the way, with its location when it is known (TS-31)",
    description = "201 when it is registered, 200 when the same report had already been registered.")
  public ResponseEntity<IncidentReportResponse> report(@Valid @RequestBody RegisterIncidentReportRequest request) {
    var result = reports.handle(request.toCommand());
    return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
      .body(IncidentReportResponse.from(result.value()));
  }

  @GetMapping("/incident-reports/{reportId}")
  @PreAuthorize("hasRole('CLINIC_ADMIN') and @siteOwnerGuard.isOwner(authentication, #siteId)")
  @Operation(summary = "An incident report of a site with the comment of the visitor (TS-31)")
  public IncidentReportResponse incidentReport(@PathVariable UUID reportId, @RequestParam UUID siteId) {
    return IncidentReportResponse.from(report.handle(new GetIncidentReportQuery(siteId, reportId)));
  }
}
