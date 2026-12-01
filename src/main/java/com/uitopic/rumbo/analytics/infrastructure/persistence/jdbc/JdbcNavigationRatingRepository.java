package com.uitopic.rumbo.analytics.infrastructure.persistence.jdbc;

import com.uitopic.rumbo.analytics.domain.model.aggregates.NavigationRating;
import com.uitopic.rumbo.analytics.domain.repositories.NavigationRatingRepository;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Stores ratings once: a repeated id or a second rating of a session changes nothing. */
@Repository
public class JdbcNavigationRatingRepository implements NavigationRatingRepository {
  private static final String INSERT = """
    INSERT INTO analytics_navigation_ratings (id, navigation_session_id, site_id, destination_node_reference, score,
      comment, rated_at)
    VALUES (:id, :sessionId, :siteId, :destination, :score, :comment, :ratedAt)
    ON CONFLICT DO NOTHING
    """;

  private final NamedParameterJdbcTemplate jdbc;

  public JdbcNavigationRatingRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean add(NavigationRating rating) {
    return jdbc.update(INSERT, new MapSqlParameterSource("id", rating.id())
      .addValue("sessionId", rating.navigationSessionId())
      .addValue("siteId", rating.siteId())
      .addValue("destination", rating.destinationNodeReference(), Types.VARCHAR)
      .addValue("score", rating.score(), Types.SMALLINT)
      .addValue("comment", rating.comment(), Types.VARCHAR)
      .addValue("ratedAt", Timestamp.from(rating.ratedAt()))) == 1;
  }

  @Override
  public Optional<NavigationRating> findById(UUID id) {
    return jdbc.query("SELECT * FROM analytics_navigation_ratings WHERE id = :id", Map.of("id", id), (row, number) ->
      new NavigationRating(row.getObject("id", UUID.class), row.getObject("navigation_session_id", UUID.class),
        row.getObject("site_id", UUID.class), row.getString("destination_node_reference"), row.getInt("score"),
        row.getString("comment"), row.getTimestamp("rated_at").toInstant())).stream().findFirst();
  }
}
