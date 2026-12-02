package com.uitopic.rumbo.shared.infrastructure.persistence.flyway;

import com.uitopic.rumbo.RumboApplication;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import java.util.stream.Stream;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Real PostgreSQL 17 with the history of the Render demo database: develop deployed V202612021200 (PR #93) before
 * V202612011200 (PR #90) existed. Local development keeps refusing that order; the demo profile applies the older
 * migration and starts, and the history stays valid once out-of-order is switched off again.
 */
@Testcontainers
class DemoOutOfOrderMigrationTest {
  private static final String LATE = "202612011200";
  private static final String NEWER = "202612021200";

  @Container static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
  @Container static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

  @TempDir Path withoutLateMigration;

  @Test
  void localDevelopmentStillRefusesToStartWithRendersMessage() throws Exception {
    String schema = renderHistory("strict");

    var result = config(schema).load().validateWithResult();
    assertThat(result.validationSuccessful).isFalse();
    assertThat(result.invalidMigrations).anySatisfy(migration -> assertThat(migration.errorDetails.errorMessage)
        .contains("Detected resolved migration not applied to database: " + LATE));
    // The application itself, with the local profiles only, stops before touching the schema.
    assertThatThrownBy(() -> start(schema, "postgres,local").close())
        .hasStackTraceContaining("Detected resolved migration not applied to database: " + LATE);
    assertThat(count(schema, "SELECT count(*) FROM information_schema.tables WHERE table_schema = '" + schema
        + "' AND table_name = 'map_obstacles'")).isZero();
  }

  @Test
  void theDemoProfileAppliesTheOlderMigrationStartsHealthyAndLeavesAValidHistory() throws Exception {
    String schema = renderHistory("demo");

    try (var context = start(schema, "postgres,local,rumbo-api-demo")) {
      int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
      var response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
          URI.create("http://127.0.0.1:" + port + "/actuator/health")).GET().build(), HttpResponse.BodyHandlers.ofString());
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body()).contains("\"status\":\"UP\"");
      assertThat(context.getBean(Flyway.class).getConfiguration().isOutOfOrder()).isTrue();
    }

    assertThat(count(schema, "SELECT count(*) FROM flyway_schema_history WHERE version = '" + LATE + "' AND success"))
        .isOne();
    // Applied after the newer one, exactly as it happens on Render.
    assertThat(count(schema, "SELECT count(*) FROM flyway_schema_history late, flyway_schema_history newer"
        + " WHERE late.version = '" + LATE + "' AND newer.version = '" + NEWER + "'"
        + " AND late.installed_rank > newer.installed_rank")).isOne();
    assertThat(count(schema, "SELECT count(*) FROM information_schema.tables WHERE table_schema = '" + schema
        + "' AND table_name = 'map_obstacles'")).isOne();
    assertThat(count(schema, "SELECT count(*) FROM information_schema.columns WHERE table_schema = '" + schema
        + "' AND table_name = 'indoor_sites' AND column_name = 'visitor_visible'")).isOne();
    // The dashboard variable and this property can be removed later: the strict default validates the history.
    assertThat(config(schema).load().validateWithResult().validationSuccessful).isTrue();
  }

  /**
   * Migrates a new schema with every migration except V202612011200, as the demo database was left by the deploy of
   * develop before PR #90.
   */
  private String renderHistory(String prefix) throws IOException, URISyntaxException {
    Path source = Path.of(getClass().getResource("/db/migration").toURI());
    Path target = withoutLateMigration.resolve(prefix);
    Files.createDirectories(target);
    try (Stream<Path> files = Files.list(source)) {
      for (Path file : files.filter(file -> !file.getFileName().toString().startsWith("V" + LATE + "__")).toList()) {
        Files.copy(file, target.resolve(file.getFileName()));
      }
    }
    String schema = prefix + "_" + UUID.randomUUID().toString().replace("-", "");
    Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .schemas(schema).defaultSchema(schema).locations("filesystem:" + target).load().migrate();
    return schema;
  }

  private ConfigurableApplicationContext start(String schema, String profiles) {
    String url = postgres.getJdbcUrl() + (postgres.getJdbcUrl().contains("?") ? "&" : "?") + "currentSchema=" + schema;
    return new SpringApplicationBuilder(RumboApplication.class).run(
        "--spring.profiles.active=" + profiles, "--spring.docker.compose.enabled=false",
        "--spring.datasource.url=" + url, "--spring.datasource.username=" + postgres.getUsername(),
        "--spring.datasource.password=" + postgres.getPassword(), "--server.address=127.0.0.1", "--server.port=0",
        "--spring.data.redis.host=" + redis.getHost(), "--spring.data.redis.port=" + redis.getMappedPort(6379),
        "--rumbo.security.jwt.secret=flyway-out-of-order-test-only-secret-at-least-32-bytes",
        "--rumbo.subscriptions.stripe.secret-key=", "--rumbo.communications.email.enabled=false",
        "--rumbo.communications.delivery.scheduler.enabled=false");
  }

  private FluentConfiguration config(String schema) {
    return Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .schemas(schema).defaultSchema(schema).locations("classpath:db/migration");
  }

  private long count(String schema, String sql) throws SQLException {
    try (Connection connection = postgres.createConnection("")) {
      connection.setSchema(schema);
      try (var statement = connection.createStatement(); var result = statement.executeQuery(sql)) {
        result.next();
        return result.getLong(1);
      }
    }
  }
}
