package com.uitopic.rumbo.analytics.application.ports;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Map the visitors of a site navigate with. Analytics reads it from Planning without sharing its model. */
public interface PublishedSiteMap {
  /** @return the current published map, empty if the site does not exist or has not published one */
  Optional<SiteMap> of(UUID siteId);

  /**
   * @param floors plan of each floor
   * @param nodeFloors floor of each node, by its reference
   */
  record SiteMap(Map<UUID, Plan> floors, Map<String, UUID> nodeFloors) {
    public SiteMap {
      floors = Map.copyOf(floors);
      nodeFloors = Map.copyOf(nodeFloors);
    }
  }

  /** Size of a floor plan, in its own units. */
  record Plan(double width, double height) {
    public boolean contains(double x, double y) { return x >= 0 && x <= width && y >= 0 && y <= height; }
  }
}
