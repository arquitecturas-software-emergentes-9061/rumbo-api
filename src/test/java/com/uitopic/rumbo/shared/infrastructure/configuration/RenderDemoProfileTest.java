package com.uitopic.rumbo.shared.infrastructure.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;

/** The demo settings apply only on the Render service named rumbo-api-demo. */
class RenderDemoProfileTest {
  @Configuration
  static class Empty {}

  private ConfigurableApplicationContext start(String... properties) {
    return new SpringApplicationBuilder(Empty.class).web(WebApplicationType.NONE)
      .properties("spring.main.banner-mode=off").properties(properties).run();
  }

  @Test
  void outsideRenderTheMapperStaysLocal() {
    try (var context = start()) {
      var environment = context.getEnvironment();
      assertThat(environment.getActiveProfiles()).doesNotContain("rumbo-api-demo");
      assertThat(environment.getProperty("rumbo.planning.structural-mapper.url"))
        .isEqualTo("http://localhost:8010");
      assertThat(environment.getProperty("rumbo.planning.structural-mapper.read-timeout-ms")).isEqualTo("30000");
    }
  }

  @Test
  void onTheRenderDemoServiceTheLiveMapperWinsOverTheDashboardVariable() {
    try (var context = start("RENDER_SERVICE_NAME=rumbo-api-demo",
        "STRUCTURAL_MAPPER_URL=https://old-dashboard-value.example")) {
      var environment = context.getEnvironment();
      assertThat(environment.getActiveProfiles()).contains("rumbo-api-demo");
      assertThat(environment.getProperty("rumbo.planning.structural-mapper.url"))
        .endsWith(".trycloudflare.com");
      assertThat(environment.getProperty("rumbo.planning.structural-mapper.read-timeout-ms")).isEqualTo("120000");
    }
  }

  @Test
  void anotherRenderServiceGetsNoDemoSettings() {
    try (var context = start("RENDER_SERVICE_NAME=rumbo-structural-mapper")) {
      assertThat(context.getEnvironment().getProperty("rumbo.planning.structural-mapper.url"))
        .isEqualTo("http://localhost:8010");
    }
  }
}
