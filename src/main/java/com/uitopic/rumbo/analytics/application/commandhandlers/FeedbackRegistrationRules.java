package com.uitopic.rumbo.analytics.application.commandhandlers;

import com.uitopic.rumbo.analytics.application.ports.PublishedSiteMap;
import com.uitopic.rumbo.analytics.application.ports.PublishedSiteMap.Plan;
import com.uitopic.rumbo.analytics.application.ports.PublishedSiteMap.SiteMap;
import com.uitopic.rumbo.analytics.domain.exceptions.InvalidFeedbackLocationException;
import com.uitopic.rumbo.analytics.domain.exceptions.MetricsUnavailableException;
import com.uitopic.rumbo.analytics.domain.exceptions.SessionNotFinishedException;
import com.uitopic.rumbo.analytics.domain.exceptions.SessionSiteMismatchException;
import com.uitopic.rumbo.analytics.domain.model.aggregates.IncidentReport;
import com.uitopic.rumbo.analytics.domain.model.aggregates.NavigationRating;
import com.uitopic.rumbo.analytics.domain.model.valueobjects.NavigationEventType;
import com.uitopic.rumbo.analytics.domain.repositories.NavigationEventRepository;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Consistency of new feedback with the session facts (TS-30) and the published map of its site (TS-31). A submission
 * that is already registered is not checked again, because the map may have changed since.
 */
@Component
public class FeedbackRegistrationRules {
  private final NavigationEventRepository sessions;
  private final ObjectProvider<PublishedSiteMap> maps;

  public FeedbackRegistrationRules(NavigationEventRepository sessions, ObjectProvider<PublishedSiteMap> maps) {
    this.sessions = sessions;
    this.maps = maps;
  }

  public void check(NavigationRating rating) {
    SiteMap map = publishedMap(rating.siteId());
    if (!sessions.existsBySessionIdAndSiteIdAndType(rating.navigationSessionId(), rating.siteId(),
        NavigationEventType.NAVIGATION_FINISHED)) {
      if (!sessions.existsBySessionIdAndSiteId(rating.navigationSessionId(), rating.siteId())
          && sessions.existsBySessionId(rating.navigationSessionId())) {
        throw new SessionSiteMismatchException();
      }
      throw new SessionNotFinishedException();
    }
    String destination = rating.destinationNodeReference();
    if (destination != null && !map.nodeFloors().containsKey(destination)) {
      throw new InvalidFeedbackLocationException("The destination is not in the published map of the site");
    }
  }

  public void check(IncidentReport report) {
    SiteMap map = publishedMap(report.siteId());
    UUID session = report.navigationSessionId();
    if (session != null && !sessions.existsBySessionIdAndSiteId(session, report.siteId())) {
      throw new SessionSiteMismatchException();
    }
    if (report.floorId() == null) return;
    Plan plan = map.floors().get(report.floorId());
    if (plan == null) {
      throw new InvalidFeedbackLocationException("The floor is not in the published map of the site");
    }
    if (report.nodeReference() != null && !report.floorId().equals(map.nodeFloors().get(report.nodeReference()))) {
      throw new InvalidFeedbackLocationException("The node is not on that floor of the published map");
    }
    if (report.hasPosition() && !plan.contains(report.x(), report.y())) {
      throw new InvalidFeedbackLocationException("The position is outside the plan of the floor");
    }
  }

  private SiteMap publishedMap(UUID siteId) {
    PublishedSiteMap published = maps.getIfAvailable();
    if (published == null) throw new MetricsUnavailableException("The published maps are not available");
    return published.of(siteId)
      .orElseThrow(() -> new InvalidFeedbackLocationException("The site has no published map"));
  }
}
