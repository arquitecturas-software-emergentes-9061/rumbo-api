package com.uitopic.rumbo.analytics.domain;

import com.uitopic.rumbo.analytics.domain.model.aggregates.IncidentReport;
import com.uitopic.rumbo.analytics.domain.model.aggregates.NavigationRating;
import com.uitopic.rumbo.analytics.domain.model.valueobjects.IncidentCategory;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/** Rules of the ratings and incident reports of the visitors (TS-31). */
class NavigationFeedbackRegistrationDomainTest {
  private static final Instant NOW = Instant.parse("2026-12-01T15:00:00.123456789Z");
  private static final UUID ID = UUID.randomUUID();
  private static final UUID SESSION = UUID.randomUUID();
  private static final UUID SITE = UUID.randomUUID();
  private static final UUID FLOOR = UUID.randomUUID();

  @ParameterizedTest
  @ValueSource(ints = {0, 6, -1})
  void aScoreOutOfRangeIsRejected(int score) {
    assertThatIllegalArgumentException().isThrownBy(() -> rating(score, null, NOW));
  }

  @Test
  void theCommentIsTrimmedAndLimited() {
    assertThat(rating(5, "  Muy claro  ", NOW).comment()).isEqualTo("Muy claro");
    assertThat(rating(5, "   ", NOW).comment()).isNull();
    assertThat(rating(5, "a".repeat(500), NOW).comment()).hasSize(500);
    assertThatIllegalArgumentException().isThrownBy(() -> rating(5, "a".repeat(501), NOW));
    assertThatIllegalArgumentException().isThrownBy(() -> rating(5, "a\0b", NOW));
  }

  @Test
  void theSameSubmissionIsRecognizedWheneverItArrives() {
    NavigationRating first = rating(5, "Bien", NOW);

    assertThat(first.sameSubmission(rating(5, " Bien ", NOW.plusSeconds(60)))).isTrue();
    assertThat(first.sameSubmission(rating(4, "Bien", NOW))).isFalse();
    assertThat(first.sameSubmission(rating(5, "Mal", NOW))).isFalse();
    assertThat(report(FLOOR, null, 0.0, 1.0).sameSubmission(report(FLOOR, null, -0.0, 1.0))).isTrue();
    assertThat(report(FLOOR, null, 2.0, 1.0).sameSubmission(report(FLOOR, null, 3.0, 1.0))).isFalse();
  }

  @Test
  void theLocationOfAReportIsComplete() {
    assertThat(report(null, null, null, null).hasPosition()).isFalse();
    assertThat(report(FLOOR, "nodo", 1.0, 2.0).hasPosition()).isTrue();
    assertThatIllegalArgumentException().isThrownBy(() -> report(FLOOR, null, 1.0, null));
    assertThatIllegalArgumentException().isThrownBy(() -> report(null, null, 1.0, 2.0));
    assertThatIllegalArgumentException().isThrownBy(() -> report(null, "nodo", null, null));
    assertThatIllegalArgumentException().isThrownBy(() -> report(FLOOR, null, Double.NaN, 2.0));
  }

  @Test
  void theEventsCarryTheFeedbackWithoutItsComment() {
    var rated = rating(4, "Privado", NOW).toEvent();
    var reported = report(FLOOR, "nodo", 1.0, 2.0).toEvent();

    assertThat(rated.ratingId()).isEqualTo(ID);
    assertThat(rated.score()).isEqualTo(4);
    assertThat(rated.toString()).doesNotContain("Privado");
    assertThat(reported.reportId()).isEqualTo(ID);
    assertThat(reported.category()).isEqualTo(IncidentCategory.BLOCKED_PATH);
    assertThat(reported.toString()).doesNotContain("Privado");
  }

  private static NavigationRating rating(int score, String comment, Instant at) {
    return new NavigationRating(ID, SESSION, SITE, null, score, comment, at);
  }

  private static IncidentReport report(UUID floor, String node, Double x, Double y) {
    return new IncidentReport(ID, SESSION, SITE, floor, node, IncidentCategory.BLOCKED_PATH, x, y, "Privado", NOW);
  }
}
