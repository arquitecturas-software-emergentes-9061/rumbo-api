package com.uitopic.rumbo.planning.infrastructure.persistence.jdbc;

import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("postgres")
public class VisitorSites {
  private final JdbcTemplate db;
  public VisitorSites(JdbcTemplate db) { this.db = db; }

  public record Site(UUID id, String name, UUID clinicId, String clinicName) {}

  private static final String PUBLISHED = """
      EXISTS (SELECT 1 FROM indoor_maps m JOIN map_versions v ON v.map_id = m.id
        WHERE m.site_id = s.id AND v.status = 'PUBLISHED')
      """;

  public List<Site> catalog(UUID owner) {
    return db.query("SELECT s.id, s.name, COALESCE(c.id, s.id), COALESCE(c.name, s.name) FROM indoor_sites s LEFT JOIN planning_clinics c ON c.id = s.clinic_id "
        + (owner == null ? "WHERE s.visitor_visible AND c.id IS NOT NULL AND " : "WHERE s.owner_user_id = ? AND ")
        + PUBLISHED + " ORDER BY c.name, s.name",
        (rs, i) -> new Site(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4)), owner == null ? new Object[0] : new Object[]{owner});
  }

  public boolean canVisit(UUID siteId) {
    return Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM indoor_sites s "
        + "WHERE s.id = ? AND s.clinic_id IS NOT NULL AND s.visitor_visible AND " + PUBLISHED + ")", Boolean.class, siteId));
  }

  public boolean visible(UUID siteId) {
    return Boolean.TRUE.equals(db.queryForObject(
        "SELECT EXISTS(SELECT 1 FROM indoor_sites WHERE id = ? AND visitor_visible)", Boolean.class, siteId));
  }

  public void setVisible(UUID siteId, boolean visible) {
    db.update("UPDATE indoor_sites SET visitor_visible = ? WHERE id = ?", visible, siteId);
  }
}
