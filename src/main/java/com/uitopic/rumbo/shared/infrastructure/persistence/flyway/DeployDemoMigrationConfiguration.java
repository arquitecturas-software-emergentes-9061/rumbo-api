package com.uitopic.rumbo.shared.infrastructure.persistence.flyway;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.stream.Stream;
import org.flywaydb.core.api.Location;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.flyway.FlywayConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Keeps databases previously run from deploy readable by develop, without granting demo plans to fresh databases. */
@Configuration(proxyBeanMethods = false)
public class DeployDemoMigrationConfiguration {
  public static final String SCRIPT = "R__deploy_demo_active_subscriptions.sql";
  public static final String LOCATION = "classpath:db/deploy-demo";
  private static final Logger LOG = LoggerFactory.getLogger(DeployDemoMigrationConfiguration.class);

  @Bean
  FlywayConfigurationCustomizer deployDemoHistoryCompatibility(
      @Value("${rumbo.deployment.demo-subscriptions.enabled:false}") boolean explicitlyEnabled) {
    return configuration -> {
      if (!explicitlyEnabled && !hasAppliedDemoMigration(configuration)) return;
      Location compatibility = new Location(LOCATION);
      if (Arrays.asList(configuration.getLocations()).contains(compatibility)) return;
      configuration.locations(Stream.concat(Arrays.stream(configuration.getLocations()), Stream.of(compatibility))
          .toArray(Location[]::new));
      LOG.info("Including the original deploy demo migration ({})",
          explicitlyEnabled ? "demo explicitly enabled" : "existing Flyway history");
    };
  }

  private static boolean hasAppliedDemoMigration(FluentConfiguration configuration) {
    try (Connection connection = configuration.getDataSource().getConnection()) {
      String schema = configuration.getDefaultSchema();
      if (schema == null && configuration.getSchemas().length > 0) schema = configuration.getSchemas()[0];
      if (schema == null) schema = connection.getSchema();
      String table = configuration.getTable();
      boolean exists = false;
      try (var tables = connection.getMetaData().getTables(connection.getCatalog(), schema, table, new String[]{"TABLE"})) {
        // JDBC table patterns treat underscores as wildcards; accept only the exact configured table.
        while (tables.next()) {
          if (table.equals(tables.getString("TABLE_NAME")) && schema.equals(tables.getString("TABLE_SCHEM"))) {
            exists = true;
            break;
          }
        }
      }
      if (!exists) return false;
      String sql = "SELECT \"type\", \"success\" FROM " + quoted(schema) + "." + quoted(table)
          + " WHERE \"script\" = ? ORDER BY \"installed_rank\" DESC LIMIT 1";
      try (var statement = connection.prepareStatement(sql)) {
        statement.setString(1, SCRIPT);
        try (var result = statement.executeQuery()) {
          // A repair/deletion entry is not an instruction to enable demo provisioning again.
          return result.next() && "SQL".equals(result.getString("type")) && result.getBoolean("success");
        }
      }
    } catch (SQLException failure) {
      throw new IllegalStateException("Could not inspect Flyway history for deploy compatibility", failure);
    }
  }

  private static String quoted(String identifier) {
    return "\"" + identifier.replace("\"", "\"\"") + "\"";
  }
}
