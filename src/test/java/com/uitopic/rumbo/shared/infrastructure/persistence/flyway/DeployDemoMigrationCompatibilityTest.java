package com.uitopic.rumbo.shared.infrastructure.persistence.flyway;

import com.uitopic.rumbo.RumboApplication;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

/** Real PostgreSQL 17: reproduce Render's existing history and migrate without repair or validation bypass. */
@Testcontainers
class DeployDemoMigrationCompatibilityTest {
  @Container static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
  @Container static final GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
  private final DeployDemoMigrationConfiguration compatibility = new DeployDemoMigrationConfiguration();

  @Test
  void recognizesTheDeployHistoryAndAppliesPendingDevelopMigrationsWithoutLosingData() throws Exception {
    String schema = schema("legacy");
    config(schema).target("202611301210").load().migrate();
    UUID owner = administrator(schema);
    config(schema).target("202611301210").locations("classpath:db/migration", DeployDemoMigrationConfiguration.LOCATION)
        .load().migrate();
    String subscription = scalar(schema, "SELECT id::text FROM subscriptions_subscriptions WHERE owner_user_id='" + owner + "'");
    assertThat(subscription).isNotBlank();

    // This is the exact failure when switching the Render service from deploy to develop.
    var broken = config(schema).load().validateWithResult();
    assertThat(broken.validationSuccessful).isFalse();
    assertThat(broken.invalidMigrations).anySatisfy(migration ->
        assertThat(migration.errorDetails.errorMessage).contains("Detected applied migration not resolved locally: deploy demo active subscriptions"));

    FluentConfiguration repairedSource = config(schema);
    compatibility.deployDemoHistoryCompatibility(false).customize(repairedSource);
    assertThat(repairedSource.getLocations()).extracting(Object::toString).contains(DeployDemoMigrationConfiguration.LOCATION);
    repairedSource.load().migrate();
    assertThat(scalar(schema, "SELECT id::text FROM subscriptions_subscriptions WHERE owner_user_id='" + owner + "'"))
        .isEqualTo(subscription);
    assertThat(scalar(schema, "SELECT email FROM identity_users WHERE id='" + owner + "'"))
        .endsWith("@example.test");
    assertThat(scalar(schema, "SELECT success::text FROM flyway_schema_history WHERE version='202612010900'"))
        .isEqualTo("true");
    assertThat(scalar(schema, "SELECT count(*)::text FROM subscriptions_subscriptions")).isEqualTo("1");
  }

  @Test
  void theActualSpringApplicationBootsAndReportsHealthyAgainstTheDeployDatabase() throws Exception {
    String schema = schema("boot");
    config(schema).target("202611301210").load().migrate();
    UUID owner = administrator(schema);
    config(schema).target("202611301210").locations("classpath:db/migration", DeployDemoMigrationConfiguration.LOCATION)
        .load().migrate();
    String subscription = scalar(schema, "SELECT id::text FROM subscriptions_subscriptions WHERE owner_user_id='" + owner + "'");
    String url = postgres.getJdbcUrl() + (postgres.getJdbcUrl().contains("?") ? "&" : "?") + "currentSchema=" + schema;

    try (var context = new SpringApplicationBuilder(RumboApplication.class).run(
        "--spring.profiles.active=postgres,local", "--spring.docker.compose.enabled=false",
        "--spring.datasource.url=" + url, "--spring.datasource.username=" + postgres.getUsername(),
        "--spring.datasource.password=" + postgres.getPassword(), "--server.address=127.0.0.1", "--server.port=0",
        "--spring.data.redis.host=" + redis.getHost(), "--spring.data.redis.port=" + redis.getMappedPort(6379),
        "--rumbo.security.jwt.secret=flyway-compatibility-test-only-secret-at-least-32-bytes",
        "--rumbo.communications.email.enabled=false", "--rumbo.communications.delivery.scheduler.enabled=false")) {
      int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
      var response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
          URI.create("http://127.0.0.1:" + port + "/actuator/health")).GET().build(), HttpResponse.BodyHandlers.ofString());
      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body()).contains("\"status\":\"UP\"");
      assertThat(context.getBean(Flyway.class).getConfiguration().getLocations())
          .extracting(Object::toString).contains(DeployDemoMigrationConfiguration.LOCATION);
      assertThat(scalar(schema, "SELECT id::text FROM subscriptions_subscriptions WHERE owner_user_id='" + owner + "'"))
          .isEqualTo(subscription);
    }
  }

  @Test
  void freshAndNormalDatabasesNeverReceiveFreeDemoPlans() throws Exception {
    String schema = schema("normal");
    FluentConfiguration first = config(schema);
    compatibility.deployDemoHistoryCompatibility(false).customize(first);
    first.load().migrate();
    administrator(schema);
    FluentConfiguration restart = config(schema);
    compatibility.deployDemoHistoryCompatibility(false).customize(restart);
    restart.load().migrate();
    assertThat(scalar(schema, "SELECT count(*)::text FROM subscriptions_subscriptions")).isEqualTo("0");
    assertThat(scalar(schema, "SELECT count(*)::text FROM flyway_schema_history WHERE script='"
        + DeployDemoMigrationConfiguration.SCRIPT + "'")).isEqualTo("0");
  }

  @Test
  void newDemoDatabaseRequiresExplicitOptInAndProvisioningIsIdempotent() throws Exception {
    String schema = schema("optin");
    config(schema).load().migrate();
    UUID owner = administrator(schema);
    FluentConfiguration enabled = config(schema);
    compatibility.deployDemoHistoryCompatibility(true).customize(enabled);
    enabled.load().migrate();
    String subscription = scalar(schema, "SELECT id::text FROM subscriptions_subscriptions WHERE owner_user_id='" + owner + "'");
    assertThat(scalar(schema, "SELECT plan_code FROM subscriptions_subscriptions WHERE owner_user_id='" + owner + "'"))
        .isEqualTo("ENTERPRISE");
    FluentConfiguration restart = config(schema);
    compatibility.deployDemoHistoryCompatibility(false).customize(restart);
    restart.load().migrate();
    assertThat(scalar(schema, "SELECT id::text FROM subscriptions_subscriptions WHERE owner_user_id='" + owner + "'"))
        .isEqualTo(subscription);
    assertThat(scalar(schema, "SELECT count(*)::text FROM subscriptions_subscriptions")).isEqualTo("1");
  }

  private FluentConfiguration config(String schema) {
    return Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .schemas(schema).defaultSchema(schema).locations("classpath:db/migration");
  }

  private String schema(String prefix) { return prefix + "_" + UUID.randomUUID().toString().replace("-", ""); }

  private UUID administrator(String schema) throws SQLException {
    UUID id = UUID.randomUUID();
    try (Connection connection = postgres.createConnection("")) {
      connection.setSchema(schema);
      try (var statement = connection.prepareStatement("""
          INSERT INTO identity_users (id,email,password_hash,role,status,created_at,updated_at)
          VALUES (?,?,'test-only-hash','CLINIC_ADMIN','ACTIVE',now(),now())
          """)) {
        statement.setObject(1, id);
        statement.setString(2, id + "@example.test");
        statement.executeUpdate();
      }
    }
    return id;
  }

  private String scalar(String schema, String sql) throws SQLException {
    try (Connection connection = postgres.createConnection("")) {
      connection.setSchema(schema);
      try (var statement = connection.createStatement(); var result = statement.executeQuery(sql)) {
        return result.next() ? result.getString(1) : null;
      }
    }
  }
}
