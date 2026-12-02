package com.uitopic.rumbo.analytics.interfaces;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.uitopic.rumbo.TestcontainersConfiguration;
import com.uitopic.rumbo.analytics.application.commandhandlers.RegisterIncidentReportCommandHandler;
import com.uitopic.rumbo.analytics.domain.model.commands.RegisterIncidentReportCommand;
import com.uitopic.rumbo.analytics.domain.model.valueobjects.IncidentCategory;
import com.uitopic.rumbo.planning.domain.model.aggregates.IndoorMap;
import com.uitopic.rumbo.planning.domain.model.commands.PublishMapVersionCommand;
import com.uitopic.rumbo.planning.domain.model.valueobjects.ConnectionAccessibility;
import com.uitopic.rumbo.planning.domain.model.valueobjects.ConnectionType;
import com.uitopic.rumbo.planning.domain.model.valueobjects.MapScale;
import com.uitopic.rumbo.planning.domain.model.valueobjects.NodeType;
import com.uitopic.rumbo.planning.domain.model.valueobjects.PlanCoordinateSpace;
import com.uitopic.rumbo.planning.domain.repositories.IndoorMapRepository;
import com.uitopic.rumbo.planning.domain.services.IndoorMapCommandService;
import com.uitopic.rumbo.subscriptions.SubscriptionTestSeeds;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Registration of the feedback (TS-31) through the real chain: JWT, published map, PostgreSQL, events and notices. */
@SpringBootTest(properties = {"rumbo.planning.editing.enabled=true", "rumbo.planning.publication.enabled=true",
  "rumbo.communications.delivery.scheduler.enabled=false"})
@ActiveProfiles("postgres")
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
class NavigationFeedbackRegistrationIntegrationTest {
  private static final String PASSWORD = "Rumbo2026";
  private static final String RATINGS = "/api/v1/analytics/navigation-ratings";
  private static final String REPORTS = "/api/v1/analytics/incident-reports";

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper mapper;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate transactions;
  @Autowired IndoorMapRepository maps;
  @Autowired IndoorMapCommandService mapCommands;
  @Autowired RegisterIncidentReportCommandHandler registerReport;

  private String owner;
  private String patient;
  private Place place;
  private Place other;

  @BeforeEach
  void ownerWithTwoPublishedSites() throws Exception {
    owner = administrator();
    patient = tokenOf(register("PATIENT"));
    place = publishedSite(owner, "Sede Central");
    other = publishedSite(owner, "Sede Norte");
  }

  @Test
  void aRatingIsStoredAndReachesTheDashboard() throws Exception {
    UUID session = finishedSession(place);
    Map<String, Object> rating = rating(session);
    rating.put("comment", "  Muy claro  ");

    send(patient, RATINGS, rating).andExpect(status().isCreated())
      .andExpect(jsonPath("$.id").value(rating.get("id").toString()))
      .andExpect(jsonPath("$.comment").value("Muy claro"))
      .andExpect(jsonPath("$.ratedAt").exists());

    assertThat(rows("analytics_navigation_ratings", rating.get("id"))).isEqualTo(1);
    as(owner, get("/api/v1/analytics/navigation-sessions/{id}/feedback", session)
        .param("siteId", place.site().toString())).andExpect(status().isOk())
      .andExpect(jsonPath("$.rating.score").value(5))
      .andExpect(jsonPath("$.rating.destinationNodeReference").value(place.destination()));
  }

  @Test
  void aReportReachesTheDashboardAndNotifiesOnlyTheOwner() throws Exception {
    String stranger = administrator();
    Map<String, Object> report = report();
    report.put("comment", "Pasillo cerrado por obras");
    send(patient, REPORTS, report).andExpect(status().isCreated());

    as(owner, listing()).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
      .andExpect(jsonPath("$.items[0].x").value(3.0));
    String notices = as(owner, get("/api/v1/notifications").param("type", "INCIDENT_REPORTED"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
      .andExpect(jsonPath("$.items[0].priority").value("HIGH"))
      .andExpect(jsonPath("$.items[0].siteId").value(place.site().toString()))
      .andReturn().getResponse().getContentAsString();
    assertThat(notices).doesNotContain("obras");
    as(stranger, get("/api/v1/notifications").param("type", "INCIDENT_REPORTED"))
      .andExpect(jsonPath("$.total").value(0));
  }

  @Test
  void onlyTheOwnerOfTheSiteReadsTheCommentOfAReport() throws Exception {
    Map<String, Object> report = report();
    report.put("comment", "Rampa bloqueada");
    send(patient, REPORTS, report).andExpect(status().isCreated());

    as(owner, detail(report, place)).andExpect(status().isOk())
      .andExpect(jsonPath("$.comment").value("Rampa bloqueada"))
      .andExpect(jsonPath("$.nodeReference").value(place.start()));
    as(owner, detail(report, other)).andExpect(status().isNotFound())
      .andExpect(jsonPath("$.code").value("INCIDENT_REPORT_NOT_FOUND"));
    as(administrator(), detail(report, place)).andExpect(status().isForbidden());
    as(patient, detail(report, place)).andExpect(status().isForbidden());
    mvc.perform(detail(report, place)).andExpect(status().isUnauthorized());
  }

  @Test
  void aReportNeedsNeitherSessionNorLocation() throws Exception {
    Map<String, Object> report = report();
    report.keySet().removeAll(List.of("floorId", "nodeReference", "x", "y"));

    send(patient, REPORTS, report).andExpect(status().isCreated());

    as(owner, get("/api/v1/analytics/feedback-summary").param("siteId", place.site().toString())
        .param("from", Instant.now().minusSeconds(3600).toString())
        .param("to", Instant.now().plusSeconds(3600).toString()))
      .andExpect(jsonPath("$.incidentsWithoutPosition").value(1));
  }

  @Test
  void registrationNeedsASessionAndAnOwnSiteForAdministrators() throws Exception {
    Map<String, Object> rating = rating(finishedSession(place));
    for (Map.Entry<String, Map<String, Object>> call : Map.of(RATINGS, rating, REPORTS, report()).entrySet()) {
      mvc.perform(post(call.getKey()).contentType(MediaType.APPLICATION_JSON)
        .content(mapper.writeValueAsString(call.getValue()))).andExpect(status().isUnauthorized());
      send(administrator(), call.getKey(), call.getValue()).andExpect(status().isForbidden());
      send(owner, call.getKey(), call.getValue()).andExpect(status().isCreated());
    }
  }

  @Test
  void anExpiredPlanDoesNotSilenceTheVisitors() throws Exception {
    UUID session = finishedSession(place);
    SubscriptionTestSeeds.subscription(jdbc, SubscriptionTestSeeds.ownerOf(owner), "BASIC", true);

    send(patient, RATINGS, rating(session)).andExpect(status().isCreated());
    send(patient, REPORTS, report()).andExpect(status().isCreated());
  }

  @Test
  void onlyAFinishedSessionOfTheSiteIsRated() throws Exception {
    rejected(RATINGS, rating(UUID.randomUUID()), 409, "SESSION_NOT_FINISHED");
    UUID started = UUID.randomUUID();
    record(place, started, "NAVIGATION_STARTED");
    rejected(RATINGS, rating(started), 409, "SESSION_NOT_FINISHED");
    rejected(RATINGS, rating(finishedSession(other)), 422, "SESSION_SITE_MISMATCH");
  }

  @Test
  void theSessionOfAReportBelongsToItsSite() throws Exception {
    Map<String, Object> report = report();
    report.put("navigationSessionId", finishedSession(other));
    rejected(REPORTS, report, 422, "SESSION_SITE_MISMATCH");
    UUID started = UUID.randomUUID();
    record(place, started, "NAVIGATION_STARTED");
    report.put("navigationSessionId", started);
    send(patient, REPORTS, report).andExpect(status().isCreated());
  }

  @Test
  void theLocationBelongsToThePublishedMapOfTheSite() throws Exception {
    rejected(REPORTS, with(report(), "floorId", other.floor()), 422, "INVALID_FEEDBACK_LOCATION");
    rejected(REPORTS, with(report(), "nodeReference", other.start()), 422, "INVALID_FEEDBACK_LOCATION");
    rejected(REPORTS, with(report(), "x", 100.01), 422, "INVALID_FEEDBACK_LOCATION");
    rejected(REPORTS, with(report(), "y", -0.01), 422, "INVALID_FEEDBACK_LOCATION");
    rejected(REPORTS, with(report(), "siteId", UUID.randomUUID()), 422, "INVALID_FEEDBACK_LOCATION");
    rejected(REPORTS, with(report(), "siteId", site(owner, "Sin mapa")), 422, "INVALID_FEEDBACK_LOCATION");
    rejected(RATINGS, with(rating(finishedSession(place)), "destinationNodeReference", other.destination()), 422,
      "INVALID_FEEDBACK_LOCATION");
    send(patient, REPORTS, with(with(report(), "x", 100), "y", 0)).andExpect(status().isCreated());
  }

  @ParameterizedTest
  @CsvSource({"score,0", "score,6", "score,4.5", "score,", "id,", "id,abc", "navigationSessionId,", "siteId,"})
  void anInvalidRatingIsRejected(String field, String value) throws Exception {
    Map<String, Object> rating = with(rating(finishedSession(place)), field, value);
    send(patient, RATINGS, rating).andExpect(status().isBadRequest());
    assertThat(rows("analytics_navigation_ratings", "site_id", place.site())).isZero();
  }

  @ParameterizedTest
  @CsvSource({"category,FIRE", "category,", "id,", "siteId,", "x,", "x,NaN", "floorId,"})
  void anInvalidReportIsRejected(String field, String value) throws Exception {
    send(patient, REPORTS, with(report(), field, value)).andExpect(status().isBadRequest());
    assertThat(rows("analytics_incident_reports", "site_id", place.site())).isZero();
  }

  @Test
  void anInvalidCommentIsRejected() throws Exception {
    UUID session = finishedSession(place);
    for (String comment : List.of("a".repeat(501), "a\0b")) {
      send(patient, RATINGS, with(rating(session), "comment", comment)).andExpect(status().isBadRequest());
      send(patient, REPORTS, with(report(), "comment", comment)).andExpect(status().isBadRequest());
    }
  }

  @Test
  void aRetryNeverDuplicatesAndOtherContentIsAConflict() throws Exception {
    Map<String, Object> rating = rating(finishedSession(place));
    String first = send(patient, RATINGS, rating).andExpect(status().isCreated())
      .andReturn().getResponse().getContentAsString();
    String retry = send(patient, RATINGS, rating).andExpect(status().isOk())
      .andReturn().getResponse().getContentAsString();
    assertThat(mapper.readTree(retry)).isEqualTo(mapper.readTree(first));
    rejected(RATINGS, with(rating, "score", 1), 409, "FEEDBACK_CONFLICT");
    rejected(RATINGS, with(rating, "id", UUID.randomUUID()), 409, "SESSION_ALREADY_RATED");

    Map<String, Object> report = report();
    send(patient, REPORTS, report).andExpect(status().isCreated());
    send(patient, REPORTS, report).andExpect(status().isOk());
    rejected(REPORTS, with(report, "category", "OTHER"), 409, "FEEDBACK_CONFLICT");
    as(owner, get("/api/v1/notifications").param("type", "INCIDENT_REPORTED")).andExpect(jsonPath("$.total").value(1));
    as(owner, listing()).andExpect(jsonPath("$.total").value(1));
  }

  @Test
  void aRetryRecoversAListenerThatFailed() throws Exception {
    Map<String, Object> report = report();
    send(patient, REPORTS, report).andExpect(status().isCreated());
    // What a failure of both listeners after the commit would have left.
    jdbc.update("DELETE FROM analytics_feedback_facts WHERE source_id = ?", report.get("id"));
    jdbc.update("DELETE FROM communications_notifications WHERE source_event_id = ?", report.get("id"));

    send(patient, REPORTS, report).andExpect(status().isOk());

    as(owner, listing()).andExpect(jsonPath("$.total").value(1));
    as(owner, get("/api/v1/notifications").param("type", "INCIDENT_REPORTED")).andExpect(jsonPath("$.total").value(1));
  }

  @Test
  void aRolledBackRegistrationLeavesNothing() {
    UUID id = UUID.randomUUID();
    transactions.executeWithoutResult(status -> {
      registerReport.handle(new RegisterIncidentReportCommand(id, null, place.site(), null, null,
        IncidentCategory.OTHER, null, null, null));
      status.setRollbackOnly();
    });

    assertThat(rows("analytics_incident_reports", id)).isZero();
    assertThat(rows("analytics_feedback_facts", "source_id", id)).isZero();
    assertThat(rows("communications_notifications", "source_event_id", id)).isZero();
  }

  @Test
  void twoSimultaneousRatingsOfASessionStoreOne() throws Exception {
    UUID session = finishedSession(place);

    assertThat(simultaneously(() -> code(RATINGS, rating(session)), () -> code(RATINGS, rating(session))))
      .containsExactlyInAnyOrder(201, 409);
    assertThat(rows("analytics_navigation_ratings", "navigation_session_id", session)).isEqualTo(1);
    assertThat(rows("analytics_feedback_facts", "navigation_session_id", session)).isEqualTo(1);
  }

  @Test
  void twoSimultaneousRetriesOfAReportStoreAndNotifyOnce() throws Exception {
    Map<String, Object> report = report();

    assertThat(simultaneously(() -> code(REPORTS, report), () -> code(REPORTS, report)))
      .containsExactlyInAnyOrder(201, 200);
    assertThat(rows("analytics_incident_reports", report.get("id"))).isEqualTo(1);
    assertThat(rows("analytics_feedback_facts", "source_id", report.get("id"))).isEqualTo(1);
    assertThat(rows("communications_notifications", "source_event_id", report.get("id"))).isEqualTo(1);
  }

  private List<Integer> simultaneously(Callable<Integer> first, Callable<Integer> second) throws Exception {
    CountDownLatch ready = new CountDownLatch(2);
    try (var executor = Executors.newFixedThreadPool(2)) {
      List<Integer> codes = new ArrayList<>();
      var futures = List.of(first, second).stream().map(call -> executor.submit(() -> {
        ready.countDown();
        ready.await();
        return call.call();
      })).toList();
      for (var future : futures) codes.add(future.get());
      return codes;
    }
  }

  private int code(String path, Map<String, Object> body) throws Exception {
    return send(patient, path, body).andReturn().getResponse().getStatus();
  }

  private void rejected(String path, Map<String, Object> body, int status, String code) throws Exception {
    send(patient, path, body).andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
  }

  private Map<String, Object> rating(UUID session) {
    return new HashMap<>(Map.of("id", UUID.randomUUID(), "navigationSessionId", session, "siteId", place.site(),
      "destinationNodeReference", place.destination(), "score", 5));
  }

  private Map<String, Object> report() {
    return new HashMap<>(Map.of("id", UUID.randomUUID(), "siteId", place.site(), "category", "BLOCKED_PATH",
      "floorId", place.floor(), "nodeReference", place.start(), "x", 3.0, "y", 4.0));
  }

  private static Map<String, Object> with(Map<String, Object> body, String field, Object value) {
    Map<String, Object> changed = new HashMap<>(body);
    changed.put(field, value);
    return changed;
  }

  private UUID finishedSession(Place where) throws Exception {
    UUID session = UUID.randomUUID();
    record(where, session, "NAVIGATION_FINISHED");
    return session;
  }

  private void record(Place where, UUID session, String type) throws Exception {
    send(patient, "/api/v1/analytics/navigation-events", Map.of("events", List.of(Map.of("navigationSessionId", session,
      "siteId", where.site(), "eventType", type, "occurredAt", Instant.now().toString()))))
      .andExpect(status().isAccepted());
  }

  private Place publishedSite(String token, String name) throws Exception {
    UUID site = site(token, name);
    UUID floor = UUID.randomUUID();
    UUID plan = UUID.randomUUID();
    UUID start = UUID.randomUUID();
    UUID goal = UUID.randomUUID();
    IndoorMap map = new IndoorMap(UUID.randomUUID(), site, UUID.randomUUID());
    map.addPlan(new PlanCoordinateSpace(floor, plan, 100, 100));
    map.setScale(new MapScale(floor, plan, 1));
    map.addNode(start, floor, plan, 1, 2, NodeType.ACCESS);
    map.addNode(goal, floor, plan, 2, 2, NodeType.DESTINATION);
    map.addConnection(UUID.randomUUID(), start, goal, ConnectionType.CORRIDOR, 5, 7, 0,
      ConnectionAccessibility.ACCESSIBLE, true);
    maps.saveDraft(map);
    mapCommands.handle(new PublishMapVersionCommand(site, map.id(), map.modelVersionId()));
    return new Place(site, floor, start.toString(), goal.toString());
  }

  private MockHttpServletRequestBuilder listing() {
    return get(REPORTS).param("siteId", place.site().toString())
      .param("from", Instant.now().minusSeconds(3600).toString())
      .param("to", Instant.now().plusSeconds(3600).toString());
  }

  private static MockHttpServletRequestBuilder detail(Map<String, Object> report, Place where) {
    return get(REPORTS + "/{id}", report.get("id")).param("siteId", where.site().toString());
  }

  private ResultActions send(String token, String path, Map<String, Object> body) throws Exception {
    return as(token, post(path).contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body)));
  }

  private ResultActions as(String token, MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
  }

  private int rows(String table, Object id) { return rows(table, "id", id); }

  private int rows(String table, String column, Object value) {
    return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE " + column + " = ?", Integer.class, value);
  }

  private String administrator() throws Exception {
    String token = tokenOf(register("CLINIC_ADMIN"));
    SubscriptionTestSeeds.activeEnterprise(jdbc, SubscriptionTestSeeds.ownerOf(token));
    return token;
  }

  private UUID site(String token, String name) throws Exception {
    String body = as(token, post("/api/v1/sites").contentType(MediaType.APPLICATION_JSON)
        .content("{\"name\":\"%s\"}".formatted(name)))
      .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    return UUID.fromString(mapper.readTree(body).get("id").asText());
  }

  private String register(String role) throws Exception {
    String email = role.toLowerCase() + "-" + UUID.randomUUID() + "@clinica.pe";
    mvc.perform(post("/api/v1/auth/sign-up").contentType(MediaType.APPLICATION_JSON).content("""
        {"email":"%s","password":"%s","role":"%s","fullName":"Ana Torres","clinicName":"Clinica Central",
         "acceptedTerms":true}""".formatted(email, PASSWORD, role)))
      .andExpect(status().isCreated());
    return email;
  }

  private String tokenOf(String email) throws Exception {
    String body = mvc.perform(post("/api/v1/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
      .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    return mapper.readTree(body).get("accessToken").asText();
  }

  /** A site with a published map of one 100 x 100 floor. */
  private record Place(UUID site, UUID floor, String start, String destination) { }
}
