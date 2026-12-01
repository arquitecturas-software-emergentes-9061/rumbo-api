package com.uitopic.rumbo.subscriptions.infrastructure.persistence.jdbc;

import com.uitopic.rumbo.subscriptions.application.ports.PaidOrdersReader;
import com.uitopic.rumbo.subscriptions.interfaces.acl.SubscriptionsActivationFacade.Activation;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** PostgreSQL adapter of {@link PaidOrdersReader}. */
@Repository
public class JdbcPaidOrdersReader implements PaidOrdersReader {
  private static final String PAID = """
    SELECT id, payer_user_id, plan_code, paid_at FROM subscriptions_payment_orders
    WHERE status = 'PAID' AND paid_at >= :from AND paid_at < :to
    ORDER BY paid_at, id
    """;

  private final NamedParameterJdbcTemplate jdbc;

  public JdbcPaidOrdersReader(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Activation> paidBetween(Instant from, Instant to) {
    return jdbc.query(PAID, new MapSqlParameterSource("from", Timestamp.from(from)).addValue("to", Timestamp.from(to)),
      (row, number) -> new Activation(row.getObject("id", UUID.class), row.getObject("payer_user_id", UUID.class),
        row.getString("plan_code"), row.getTimestamp("paid_at").toInstant()));
  }
}
