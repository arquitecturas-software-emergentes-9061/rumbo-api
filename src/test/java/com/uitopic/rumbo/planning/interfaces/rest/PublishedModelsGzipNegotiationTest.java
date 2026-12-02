package com.uitopic.rumbo.planning.interfaces.rest;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PublishedModelsGzipNegotiationTest {
  @Test void gzipIsSentOnlyWhenTheClientAcceptsIt() {
    assertThat(PublishedModelsController.acceptsGzip("gzip")).isTrue();
    assertThat(PublishedModelsController.acceptsGzip("gzip, deflate, br")).isTrue();
    assertThat(PublishedModelsController.acceptsGzip("br;q=1.0, GZIP;q=0.5")).isTrue();
    assertThat(PublishedModelsController.acceptsGzip(null)).isFalse();
    assertThat(PublishedModelsController.acceptsGzip("identity")).isFalse();
    assertThat(PublishedModelsController.acceptsGzip("br")).isFalse();
    assertThat(PublishedModelsController.acceptsGzip("gzip;q=0")).isFalse();
    assertThat(PublishedModelsController.acceptsGzip("gzip; q=0.000")).isFalse();
  }
}
