package com.uitopic.rumbo.analytics.infrastructure.persistence.jdbc;

import com.uitopic.rumbo.analytics.domain.model.aggregates.IncidentReport;
import com.uitopic.rumbo.analytics.domain.model.valueobjects.IncidentCategory;
import com.uitopic.rumbo.analytics.domain.repositories.IncidentReportRepository;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Stores incident reports once: a repeated id changes nothing. */
@Repository
public class JdbcIncidentReportRepository implements IncidentReportRepository {
  private static final String INSERT = """
    INSERT INTO analytics_incident_reports (id, navigation_session_id, site_id, floor_id, node_reference, category,
      position_x, position_y, comment, reported_at)
    VALUES (:id, :sessionId, :siteId, :floorId, :nodeReference, :category, :x, :y, :comment, :reportedAt)
    ON CONFLICT DO NOTHING
    """;

  private final NamedParameterJdbcTemplate jdbc;

  public JdbcIncidentReportRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean add(IncidentReport report) {
    return jdbc.update(INSERT, new MapSqlParameterSource("id", report.id())
      .addValue("sessionId", report.navigationSessionId(), Types.OTHER)
      .addValue("siteId", report.siteId())
      .addValue("floorId", report.floorId(), Types.OTHER)
      .addValue("nodeReference", report.nodeReference(), Types.VARCHAR)
      .addValue("category", report.category().name())
      .addValue("x", report.x(), Types.DOUBLE)
      .addValue("y", report.y(), Types.DOUBLE)
      .addValue("comment", report.comment(), Types.VARCHAR)
      .addValue("reportedAt", Timestamp.from(report.reportedAt()))) == 1;
  }

  @Override
  public Optional<IncidentReport> findById(UUID id) {
    return jdbc.query("SELECT * FROM analytics_incident_reports WHERE id = :id", Map.of("id", id), (row, number) ->
      new IncidentReport(row.getObject("id", UUID.class), row.getObject("navigation_session_id", UUID.class),
        row.getObject("site_id", UUID.class), row.getObject("floor_id", UUID.class), row.getString("node_reference"),
        IncidentCategory.valueOf(row.getString("category")), row.getObject("position_x", Double.class),
        row.getObject("position_y", Double.class), row.getString("comment"),
        row.getTimestamp("reported_at").toInstant())).stream().findFirst();
  }
}
