package com.uitopic.rumbo.communications.infrastructure.persistence.jdbc;

import com.uitopic.rumbo.communications.application.ports.SubscriptionNoticeCutoff;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** The migration that introduced the identification recorded the instant it ran in each database. */
@Repository
public class JdbcSubscriptionNoticeCutoff implements SubscriptionNoticeCutoff {
  private final JdbcTemplate jdbc;

  public JdbcSubscriptionNoticeCutoff(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Instant since() {
    return jdbc.queryForObject("SELECT identified_since FROM communications_subscription_notice_cutoff",
        Timestamp.class).toInstant();
  }
}
