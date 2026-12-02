package com.uitopic.rumbo.planning.domain.repositories;

import com.uitopic.rumbo.planning.domain.model.valueobjects.PublishedMapSnapshot;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Planning-owned read contract exposing only the current published graph of one site. */
public interface PublishedMapRepository {
  List<VisitorDestination> visitorDirectory();

  default List<VisitorDestination> visitorDirectory(UUID siteId) {
    return siteId == null ? visitorDirectory() : visitorDirectory().stream().filter(entry -> siteId.equals(entry.siteId())).toList();
  }

  record VisitorDestination(UUID id, UUID siteId, String siteName, UUID nodeId,
                            Integer floor, String kind, String name, String specialty) {}

  /** Visitor catalog, or only the given administrator's published sites. */
  List<com.uitopic.rumbo.planning.domain.model.valueobjects.PublishedSite> findPublishedSites(UUID ownerUserId);

  /** Returns the current published snapshot, never a draft or archived version. */
  Optional<PublishedMapSnapshot> findBySite(UUID siteId);

  /** Searches indexed entries belonging to a site's current published version. */
  List<PublishedMapSnapshot.Destination> searchDestinations(UUID siteId, String term);

  /** Distinguishes a published node of another site from an unknown node. */
  boolean existsCurrentNodeOutsideSite(UUID nodeId, UUID siteId);
}
