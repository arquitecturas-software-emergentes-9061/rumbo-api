package com.uitopic.rumbo.subscriptions.interfaces;

import com.fasterxml.jackson.databind.JsonNode;
import com.uitopic.rumbo.communications.application.commandhandlers.ReconcileSubscriptionNoticesCommandHandler;
import com.uitopic.rumbo.communications.domain.model.aggregates.Notification;
import com.uitopic.rumbo.communications.domain.repositories.NotificationRepository;
import com.uitopic.rumbo.communications.infrastructure.scheduling.SubscriptionNoticeReconciliationScheduler;
import com.uitopic.rumbo.subscriptions.SubscriptionTestSeeds;
import com.uitopic.rumbo.subscriptions.application.ports.PaymentGateway;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static com.uitopic.rumbo.subscriptions.support.StripeWebhookFixture.payload;
import static com.uitopic.rumbo.subscriptions.support.StripeWebhookFixture.randomSecret;
import static com.uitopic.rumbo.subscriptions.support.StripeWebhookFixture.signature;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * From the payment to the notice in the center, through the signed webhook and PostgreSQL, and the recovery of the
 * notices that could not be created. The scheduler is off, so each test runs the job when it needs it.
 */
@SpringBootTest(properties = {"rumbo.subscriptions.stripe.secret-key=",
    "rumbo.communications.subscription-notices.reconciliation.enabled=false"})
class SubscriptionNoticesIntegrationTest extends CheckoutIntegrationSupport {
  private static final String SECRET = randomSecret();

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("rumbo.subscriptions.stripe.webhook-secret", () -> SECRET);
  }

  @MockitoBean PaymentGateway gateway;
  @MockitoSpyBean NotificationRepository notifications;
  @Autowired ReconcileSubscriptionNoticesCommandHandler job;
  @Autowired ApplicationContext context;

  private String admin;

  @BeforeEach
  void administrator() throws Exception {
    when(gateway.createCheckoutSession(any())).thenAnswer(call -> new PaymentGateway.CheckoutSession(
        "session-" + call.<PaymentGateway.CheckoutRequest>getArgument(0).orderId(), "https://checkout.stripe.com/test"));
    identifiedSince(Instant.now().minus(Duration.ofDays(60)));
    admin = clinicAdmin();
  }

  @Test
  void aPaymentNotifiesOnlyWhoPaid() throws Exception {
    String stranger = clinicAdmin();
    UUID order = order(admin, "PROFESSIONAL");
    assertThat(notices(admin)).isEmpty();

    pay(order);

    JsonNode notice = only(admin);
    assertThat(notice.get("title").asText()).isEqualTo("Suscripción activa");
    assertThat(notice.get("message").asText()).contains("PROFESSIONAL");
    assertThat(notice.get("detail").asText()).isEqualTo("PROFESSIONAL");
    assertThat(notice.get("channel").asText()).isEqualTo("IN_APP");
    assertThat(notice.get("read").asBoolean()).isFalse();
    assertThat(source(notice)).isEqualTo(order);
    assertThat(notices(stranger)).isEmpty();
  }

  @Test
  void theSamePaymentNotifiesOnceHoweverItArrives() throws Exception {
    UUID order = order(admin, "BASIC");
    String body = payload("evt_" + UUID.randomUUID(), "checkout.session.completed", order.toString(), true);
    deliver(body);
    deliver(body);
    pay(order);

    only(admin);
  }

  @Test
  void whatIsNotAPaymentNotifiesNothing() throws Exception {
    UUID order = order(admin, "BASIC");
    String unpaid = payload("evt_" + UUID.randomUUID(), "checkout.session.completed", order.toString(), false);
    deliver(unpaid);
    String paid = payload("evt_" + UUID.randomUUID(), "checkout.session.completed", order.toString(), true);
    mvc.perform(post(PaymentConfirmationIntegrationTest.WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(paid)
        .header("Stripe-Signature", signature(paid, randomSecret()))).andExpect(status().isBadRequest());
    deliver(payload("evt_" + UUID.randomUUID(), "checkout.session.expired", order.toString(), false));
    job.handle();

    assertThat(notices(admin)).isEmpty();
  }

  @Test
  void anotherPaymentIsAnotherNotice() throws Exception {
    pay(order(admin, "BASIC"));
    pay(order(admin, "PROFESSIONAL"));

    assertThat(notices(admin)).extracting(notice -> notice.get("detail").asText())
        .containsExactly("PROFESSIONAL", "BASIC");
  }

  @Test
  void aLostNoticeIsRecoveredOnceWithTheDateOfItsPayment() throws Exception {
    UUID order = lostNotice(admin, Duration.ofHours(3));

    job.handle();
    job.handle();

    JsonNode notice = only(admin);
    assertThat(notice.get("detail").asText()).isEqualTo("BASIC");
    assertThat(source(notice)).isEqualTo(order);
    assertThat(notice.get("read").asBoolean()).isFalse();
    assertThat(Instant.parse(notice.get("createdAt").asText())).isEqualTo(paidAt(order));
  }

  @Test
  void aNoticeThatArrivedIsNotRepeatedEvenIfItWasRead() throws Exception {
    UUID order = order(admin, "BASIC");
    pay(order);
    paidAgo(order, Duration.ofHours(1));
    as(admin, post("/api/v1/notifications/{id}/read", only(admin).get("id").asText()));

    job.handle();

    assertThat(only(admin).get("read").asBoolean()).isTrue();
  }

  @Test
  void simultaneousRunsCreateOne() throws Exception {
    UUID order = lostNotice(admin, Duration.ofHours(1));
    // Both find it missing, so only the unique index can decide.
    doReturn(false).when(notifications).existsForSource(eq(order), any());
    CountDownLatch ready = new CountDownLatch(2);
    try (var executor = Executors.newFixedThreadPool(2)) {
      var runs = List.of(1, 2).stream().map(number -> executor.submit(() -> {
        ready.countDown();
        ready.await();
        return job.handle();
      })).toList();
      for (var run : runs) run.get();
    }
    reset(notifications);

    only(admin);
  }

  @Test
  void theUsualWayHasTimeToFinish() throws Exception {
    lostNotice(admin, Duration.ofMinutes(1));
    job.handle();
    assertThat(notices(admin)).isEmpty();
  }

  @Test
  void anOldPaymentIsNotNotified() throws Exception {
    lostNotice(admin, Duration.ofDays(8));
    job.handle();
    assertThat(notices(admin)).isEmpty();
  }

  @Test
  void aPaymentOfTheLastDayOfTheWindowIs() throws Exception {
    lostNotice(admin, Duration.ofDays(6).plusHours(23));
    job.handle();
    only(admin);
  }

  @Test
  void aNoticeFromBeforeTheIdentificationIsNotRepeated() throws Exception {
    UUID order = order(admin, "BASIC");
    pay(order);
    paidAgo(order, Duration.ofHours(5));
    jdbc.update("UPDATE communications_notifications SET source_event_id = NULL WHERE source_event_id = ?", order);
    identifiedSince(Instant.now().minus(Duration.ofHours(1)));

    job.handle();

    only(admin);
  }

  @Test
  void theMigrationRecordsWhenItRan() {
    assertThat(jdbc.queryForObject("SELECT count(*) FROM communications_subscription_notice_cutoff", Long.class))
        .isEqualTo(1);
    Instant identified = jdbc.queryForObject("""
        SELECT installed_on FROM flyway_schema_history WHERE version = '202612011000' AND success
        """, Timestamp.class).toInstant();
    assertThat(identified).isBefore(Instant.now().plusSeconds(5));
  }

  @Test
  void aDisabledAccountReceivesNothing() throws Exception {
    lostNotice(admin, Duration.ofHours(1));
    UUID owner = SubscriptionTestSeeds.ownerOf(admin);
    jdbc.update("UPDATE identity_users SET status = 'DISABLED' WHERE id = ?", owner);

    job.handle();

    assertThat(jdbc.queryForObject("SELECT count(*) FROM communications_notifications "
        + "WHERE recipient_user_id = ? AND type = 'SUBSCRIPTION_ACTIVATED'", Long.class, owner)).isZero();
  }

  @Test
  void oneThatFailsDoesNotStopTheOthersAndIsTriedAgain() throws Exception {
    String other = clinicAdmin();
    UUID first = lostNotice(admin, Duration.ofHours(2));
    lostNotice(other, Duration.ofHours(1));
    failFor(first);

    job.handle();
    assertThat(notices(admin)).isEmpty();
    only(other);

    reset(notifications);
    job.handle();
    only(admin);
    only(other);
  }

  @Test
  void aPlanGrantedWithoutAPaymentNotifiesNothing() throws Exception {
    SubscriptionTestSeeds.activeEnterprise(jdbc, SubscriptionTestSeeds.ownerOf(admin));
    job.handle();
    assertThat(notices(admin)).isEmpty();
  }

  @Test
  void onlyAPaidOrderIsAnActivation() throws Exception {
    // Its date alone does not make it one.
    paidAgo(order(admin, "BASIC"), Duration.ofHours(1));
    job.handle();
    assertThat(notices(admin)).isEmpty();
  }

  @Test
  void theSwitchTurnsTheJobOff() {
    assertThat(context.getBeansOfType(SubscriptionNoticeReconciliationScheduler.class)).isEmpty();
  }

  /** A payment that committed and was acknowledged, but whose notice could not be stored. */
  private UUID lostNotice(String token, Duration ago) throws Exception {
    UUID order = order(token, "BASIC");
    failFor(order);
    pay(order);
    reset(notifications);
    assertThat(jdbc.queryForObject("SELECT status FROM subscriptions_payment_orders WHERE id = ?", String.class, order))
        .isEqualTo("PAID");
    assertThat(notices(token)).isEmpty();
    paidAgo(order, ago);
    return order;
  }

  private void failFor(UUID order) {
    doThrow(new IllegalStateException("database down")).when(notifications)
        .save(argThat((Notification notice) -> notice != null && order.equals(notice.sourceEventId())));
  }

  private void identifiedSince(Instant instant) {
    jdbc.update("UPDATE communications_subscription_notice_cutoff SET identified_since = ?", Timestamp.from(instant));
  }

  private void paidAgo(UUID order, Duration ago) {
    jdbc.update("UPDATE subscriptions_payment_orders SET paid_at = ? WHERE id = ?",
        Timestamp.from(Instant.now().minus(ago)), order);
  }

  private Instant paidAt(UUID order) {
    return jdbc.queryForObject("SELECT paid_at FROM subscriptions_payment_orders WHERE id = ?", Timestamp.class, order)
        .toInstant();
  }

  private UUID source(JsonNode notice) {
    return jdbc.queryForObject("SELECT source_event_id FROM communications_notifications WHERE id = ?", UUID.class,
        UUID.fromString(notice.get("id").asText()));
  }

  private UUID order(String token, String plan) throws Exception {
    String response = mvc.perform(post(CHECKOUT).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
        .contentType(MediaType.APPLICATION_JSON).content(checkoutBody(plan)))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    return UUID.fromString(mapper.readTree(response).get("orderId").asText());
  }

  private void pay(UUID order) throws Exception {
    deliver(payload("evt_" + UUID.randomUUID(), "checkout.session.completed", order.toString(), true));
  }

  private void deliver(String body) throws Exception {
    mvc.perform(post(PaymentConfirmationIntegrationTest.WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(body)
        .header("Stripe-Signature", signature(body, SECRET))).andExpect(status().isOk());
  }

  private JsonNode only(String token) throws Exception {
    List<JsonNode> found = notices(token);
    assertThat(found).hasSize(1);
    return found.getFirst();
  }

  private List<JsonNode> notices(String token) throws Exception {
    String body = as(token, get("/api/v1/notifications").param("type", "SUBSCRIPTION_ACTIVATED"));
    return mapper.readTree(body).get("items").valueStream().toList();
  }

  private String as(String token,
      org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();
  }
}
