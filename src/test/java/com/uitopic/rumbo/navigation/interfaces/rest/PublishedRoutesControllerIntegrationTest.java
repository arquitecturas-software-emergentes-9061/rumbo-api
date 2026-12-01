package com.uitopic.rumbo.navigation.interfaces.rest;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.uitopic.rumbo.planning.domain.model.aggregates.IndoorMap;
import com.uitopic.rumbo.iam.infrastructure.security.SiteOwnerGuard;
import com.uitopic.rumbo.planning.domain.model.commands.PublishMapVersionCommand;
import com.uitopic.rumbo.planning.domain.model.valueobjects.ConnectionAccessibility;
import com.uitopic.rumbo.planning.domain.model.valueobjects.ConnectionType;
import com.uitopic.rumbo.planning.domain.model.valueobjects.MapScale;
import com.uitopic.rumbo.planning.domain.model.valueobjects.NodeType;
import com.uitopic.rumbo.planning.domain.model.valueobjects.PlanCoordinateSpace;
import com.uitopic.rumbo.planning.domain.repositories.IndoorMapRepository;
import com.uitopic.rumbo.planning.domain.services.IndoorMapCommandService;
import com.uitopic.rumbo.planning.domain.services.BeaconCommandService;
import com.uitopic.rumbo.planning.domain.model.events.MapVersionPublishedEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Published route HTTP scenarios against versioned PostgreSQL graph data. */
@SpringBootTest(properties = "rumbo.navigation.routes.enabled=true")
@AutoConfigureMockMvc
@ActiveProfiles("postgres")
@EnabledIfEnvironmentVariable(named = "RUMBO_TEST_DB_URL", matches = ".+")
@WithMockUser(roles = "CLINIC_ADMIN")
class PublishedRoutesControllerIntegrationTest {
  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry properties) {
    properties.add("spring.datasource.url", () -> System.getenv("RUMBO_TEST_DB_URL"));
    properties.add("spring.datasource.username", () -> System.getenv("RUMBO_TEST_DB_USER"));
    properties.add("spring.datasource.password", () -> System.getenv("RUMBO_TEST_DB_PASSWORD"));
  }

  @Autowired MockMvc mvc;
  @Autowired IndoorMapRepository maps;
  @Autowired IndoorMapCommandService commands;
  @Autowired JdbcTemplate jdbc;
  @Autowired BeaconCommandService beaconCommands;
  @Autowired ApplicationEventPublisher events;
  @Autowired TransactionTemplate transactions;
  @MockitoBean SiteOwnerGuard siteOwnerGuard;

  @BeforeEach void allowFixtureSites() {
    when(siteOwnerGuard.isOwner(any(), any())).thenReturn(true);
  }

  @Test
  void onlyPublishedVerticalRouteIsReturnedWithAppliedPenaltyAndAccessibility() throws Exception {
    Fixture fixture = draft(true, ConnectionAccessibility.ACCESSIBLE, true);
    mvc.perform(route(fixture.siteId(), fixture.startId(), fixture.goalId(), false))
        .andExpect(status().isNotFound());
    publish(fixture);

    mvc.perform(route(fixture.siteId(), fixture.startId(), fixture.goalId(), true))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.siteId").value(fixture.siteId().toString()))
        .andExpect(jsonPath("$.modelVersionId").value(fixture.map().modelVersionId().toString()))
        .andExpect(jsonPath("$.totalDistanceMeters").value(5.0))
        .andExpect(jsonPath("$.totalCost").value(10.0))
        .andExpect(jsonPath("$.nodes.length()").value(2))
        .andExpect(jsonPath("$.links[0].type").value("ELEVATOR"))
        .andExpect(jsonPath("$.links[0].verticalPenalty").value(3.0))
        .andExpect(jsonPath("$.links[0].accessibility").value("ACCESSIBLE"))
        .andExpect(jsonPath("$.verticalSections.length()").value(1))
        .andExpect(jsonPath("$.verticalSections[0].linkIndex").value(0))
        .andExpect(jsonPath("$.verticalSections[0].type").value("ELEVATOR"))
        .andExpect(jsonPath("$.verticalSections[0].fromFloorId")
            .value(fixture.map().nodes().getFirst().position().floorId().toString()))
        .andExpect(jsonPath("$.verticalSections[0].toFloorId")
            .value(fixture.map().nodes().getLast().position().floorId().toString()))
        .andExpect(jsonPath("$.verticalSections[0].cost").value(10.0));
    mvc.perform(route(fixture.siteId(), fixture.goalId(), fixture.startId(), false))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("ROUTE_NOT_FOUND"));
  }

  @Test
  void unknownAccessibilityIsNotOfferedAsAnAccessibleRoute() throws Exception {
    Fixture fixture = draft(false, ConnectionAccessibility.UNKNOWN, true);
    publish(fixture);
    mvc.perform(route(fixture.siteId(), fixture.startId(), fixture.goalId(), false))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.verticalSections.length()").value(0));
    mvc.perform(route(fixture.siteId(), fixture.startId(), fixture.goalId(), true))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NO_COMPATIBLE_ROUTE"))
        .andExpect(jsonPath("$.message")
            .value("No route satisfies the requested accessibility preference"))
        .andExpect(jsonPath("$.nodes").doesNotExist())
        .andExpect(jsonPath("$.links").doesNotExist());
  }

  @Test
  void unreachableDestinationRemainsRouteNotFoundWithAccessibilityPreference() throws Exception {
    Fixture fixture = draft(false, ConnectionAccessibility.ACCESSIBLE, true);
    publish(fixture);
    mvc.perform(route(fixture.siteId(), fixture.goalId(), fixture.startId(), true))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("ROUTE_NOT_FOUND"));
  }

  @Test
  void distinguishesForeignNodesFromUnknownNodesAndInvalidParameters() throws Exception {
    Fixture own = draft(false, ConnectionAccessibility.ACCESSIBLE, true);
    Fixture foreign = draft(false, ConnectionAccessibility.ACCESSIBLE, true);
    publish(own);
    publish(foreign);

    mvc.perform(route(own.siteId(), own.startId(), foreign.goalId(), false))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_ROUTE_REQUEST"));
    mvc.perform(route(own.siteId(), own.startId(), UUID.randomUUID(), false))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/sites/{siteId}/routes", own.siteId())
        .param("from", "invalid").param("to", own.goalId().toString()))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/sites/{siteId}/routes", own.siteId())
        .param("from", own.startId().toString()))
        .andExpect(status().isBadRequest());
  }

  @Test
  void invalidPublishedCoordinatesReturnDefensiveError() throws Exception {
    Fixture fixture = draft(false, ConnectionAccessibility.ACCESSIBLE, true);
    publish(fixture);
    jdbc.update("UPDATE map_nodes SET x = 999 WHERE id = ? AND model_version_id = ?",
        fixture.goalId(), fixture.map().modelVersionId());
    mvc.perform(route(fixture.siteId(), fixture.startId(), fixture.goalId(), false))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("INVALID_PUBLISHED_MODEL"));
  }

  @Test
  void publishesRouteContractInOpenApiWhenEnabled() throws Exception {
    mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
        .andExpect(jsonPath("$.paths['/api/v1/sites/{siteId}/routes'].get").exists())
        .andExpect(jsonPath("$.paths['/api/v1/sites/{siteId}/routes'].get.parameters.length()")
            .value(6))
        .andExpect(jsonPath("$.paths['/api/v1/sites/{siteId}/routes'].get.parameters[*].name")
            .value(org.hamcrest.Matchers.hasItems("avoidStairs", "prioritizeElevators")))
        .andExpect(jsonPath("$.components.schemas.PublishedRouteResponse.properties.verticalSections")
            .exists());
  }

  @Test
  void persistsPublishedSurveysAndInvalidatesThemWithoutLosingHistory() throws Exception {
    var fixture = draft(false, ConnectionAccessibility.ACCESSIBLE, false);
    var site = fixture.siteId();
    var floor = fixture.map().nodes().getFirst().position().floorId();
    var version = fixture.map().modelVersionId();
    var first = UUID.randomUUID();
    var second = UUID.randomUUID();
    var inactive = UUID.randomUUID();
    for (var beacon : List.of(first, second, inactive)) {
      jdbc.update("""
          INSERT INTO positioning_beacons(id, site_id, floor_id, identifier, x, y, active, proximity_uuid, major, minor)
          VALUES (?, ?, ?, ?, 1, 2, ?, ?, 1, 1)
          """, beacon, site, floor, beacon.toString(), !inactive.equals(beacon), beacon);
    }
    var base = "/api/v1/navigation/sites/" + site;
    mvc.perform(get(base + "/beacons")).andExpect(jsonPath("$.length()").value(0));
    publish(fixture);
    mvc.perform(get(base + "/beacons")).andExpect(jsonPath("$.length()").value(2));
    mvc.perform(get(base + "/signal-surveys").with(user("patient").roles("PATIENT")))
        .andExpect(status().isForbidden());
    var foreign = UUID.randomUUID();
    when(siteOwnerGuard.isOwner(any(), org.mockito.ArgumentMatchers.eq(foreign))).thenReturn(false);
    mvc.perform(get("/api/v1/navigation/sites/" + foreign + "/signal-surveys")).andExpect(status().isForbidden());

    var capture = surveyBody(version, floor, fixture.startId(), first, second, -50, -82);
    mvc.perform(post(base + "/signal-surveys").contentType("application/json").content(capture))
        .andExpect(status().isCreated()).andExpect(jsonPath("$.active").value(true));
    mvc.perform(post(base + "/signal-surveys").contentType("application/json").content(
        surveyBody(version, floor, fixture.goalId(), first, second, -83, -50))).andExpect(status().isCreated());
    mvc.perform(post(base + "/signal-surveys").contentType("application/json").content(
        surveyBody(version, floor, fixture.goalId(), first, inactive, -83, -50))).andExpect(status().isUnprocessableEntity());
    mvc.perform(post(base + "/signal-surveys").contentType("application/json")
        .content(capture.replace("\"sampleCount\":8", "\"sampleCount\":2"))).andExpect(status().isUnprocessableEntity());
    var time = Instant.now();
    var observations = """
        {"observations":[{"uuid":"%s","major":1,"minor":1,"rssiDbm":-50,"timestampUtc":"%s"},
        {"uuid":"%s","major":1,"minor":1,"rssiDbm":-82,"timestampUtc":"%s"}]}
        """.formatted(first, time, second, time);
    mvc.perform(post(base + "/position").contentType("application/json").content(observations))
        .andExpect(status().isOk()).andExpect(jsonPath("$.nodeId").value(fixture.startId().toString()));

    var owner = jdbc.queryForObject("select owner_user_id from indoor_sites where id = ?", UUID.class, site);
    beaconCommands.setActive(owner, site, first, false);
    beaconCommands.setActive(owner, site, first, true);
    mvc.perform(get(base + "/signal-surveys")).andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].active").value(false)).andExpect(jsonPath("$[1].active").value(false));
    mvc.perform(post(base + "/position").contentType("application/json").content(observations))
        .andExpect(status().isNoContent());

    mvc.perform(post(base + "/signal-surveys").contentType("application/json").content(capture)).andExpect(status().isCreated());
    transactions.executeWithoutResult(ignored ->
        events.publishEvent(new MapVersionPublishedEvent(site, fixture.map().id(), UUID.randomUUID(), Instant.now())));
    org.junit.jupiter.api.Assertions.assertEquals(0,
        jdbc.queryForObject("select count(*) from navigation_signal_surveys where site_id = ? and active", Integer.class, site));
  }

  private static String surveyBody(UUID model, UUID floor, UUID node, UUID first, UUID second, int a, int b) {
    return """
        {"modelVersionId":"%s","floorId":"%s","nodeId":"%s","capturedAt":"%s","signals":[
        {"uuid":"%s","major":1,"minor":1,"rssiDbm":%d,"sampleCount":8,"dispersionDb":2},
        {"uuid":"%s","major":1,"minor":1,"rssiDbm":%d,"sampleCount":8,"dispersionDb":2}]}
        """.formatted(model, floor, node, Instant.now(), first, a, second, b);
  }

  @Test
  void measuresWarmEndpointLatencyAgainstPublishedGrid() throws Exception {
    Fixture fixture = gridDraft(20, 15);
    publish(fixture);
    MockHttpServletRequestBuilder request = route(fixture.siteId(),
        fixture.startId(), fixture.goalId(), false);
    for (int i = 0; i < 10; i++) mvc.perform(request).andExpect(status().isOk());
    List<Long> millis = new ArrayList<>();
    for (int i = 0; i < 30; i++) {
      long started = System.nanoTime();
      mvc.perform(request).andExpect(status().isOk());
      millis.add((System.nanoTime() - started) / 1_000_000);
    }
    Collections.sort(millis);
    long p95 = millis.get(28);
    System.out.println("Published route, 300 nodes, 565 links, 30 warm MockMvc requests: "
        + "p95=" + p95 + "ms, max=" + millis.getLast() + "ms");
    assertTrue(p95 < 200, "TS-13 warm 300-node route p95 was " + p95 + "ms");
  }

  private MockHttpServletRequestBuilder route(UUID siteId, UUID from, UUID to,
                                              boolean accessibleOnly) {
    return get("/api/v1/sites/{siteId}/routes", siteId)
        .param("from", from.toString()).param("to", to.toString())
        .param("accessibleOnly", Boolean.toString(accessibleOnly));
  }

  private Fixture draft(boolean vertical, ConnectionAccessibility accessibility,
                        boolean oneWay) {
    UUID siteId = UUID.randomUUID();
    IndoorMap map = new IndoorMap(UUID.randomUUID(), siteId, UUID.randomUUID());
    com.uitopic.rumbo.subscriptions.SubscriptionTestSeeds.enterpriseSite(jdbc, map.siteId());
    UUID floor = UUID.randomUUID();
    UUID plan = UUID.randomUUID();
    map.addPlan(new PlanCoordinateSpace(floor, plan, 100, 100));
    map.setScale(new MapScale(floor, plan, 1));
    UUID goalFloor = vertical ? UUID.randomUUID() : floor;
    UUID goalPlan = vertical ? UUID.randomUUID() : plan;
    if (vertical) {
      map.addPlan(new PlanCoordinateSpace(goalFloor, goalPlan, 100, 100));
      map.setScale(new MapScale(goalFloor, goalPlan, 1));
    }
    UUID startId = UUID.randomUUID();
    UUID goalId = UUID.randomUUID();
    map.addNode(startId, floor, plan, 1, 2, NodeType.ACCESS);
    map.addNode(goalId, goalFloor, goalPlan, 2, 2, NodeType.DESTINATION);
    map.addConnection(UUID.randomUUID(), startId, goalId,
        vertical ? ConnectionType.ELEVATOR : ConnectionType.CORRIDOR,
        5, 7, vertical ? 3 : 0, accessibility, !oneWay);
    maps.saveDraft(map);
    return new Fixture(siteId, map, startId, goalId);
  }

  private Fixture gridDraft(int columns, int rows) {
    UUID siteId = UUID.randomUUID();
    IndoorMap map = new IndoorMap(UUID.randomUUID(), siteId, UUID.randomUUID());
    com.uitopic.rumbo.subscriptions.SubscriptionTestSeeds.enterpriseSite(jdbc, map.siteId());
    UUID floorId = UUID.randomUUID();
    UUID planVersionId = UUID.randomUUID();
    map.addPlan(new PlanCoordinateSpace(floorId, planVersionId, columns, rows));
    map.setScale(new MapScale(floorId, planVersionId, 1));
    UUID[][] nodeIds = new UUID[rows][columns];
    for (int row = 0; row < rows; row++) {
      for (int column = 0; column < columns; column++) {
        UUID nodeId = UUID.randomUUID();
        nodeIds[row][column] = nodeId;
        NodeType type = row == 0 && column == 0 ? NodeType.ACCESS
            : row == rows - 1 && column == columns - 1 ? NodeType.DESTINATION
            : NodeType.INTERSECTION;
        map.addNode(nodeId, floorId, planVersionId, column, row, type);
      }
    }
    for (int row = 0; row < rows; row++) {
      for (int column = 0; column < columns; column++) {
        if (column + 1 < columns) {
          map.addConnection(UUID.randomUUID(), nodeIds[row][column],
              nodeIds[row][column + 1], ConnectionType.CORRIDOR, 1, 1, 0,
              ConnectionAccessibility.ACCESSIBLE, true);
        }
        if (row + 1 < rows) {
          map.addConnection(UUID.randomUUID(), nodeIds[row][column],
              nodeIds[row + 1][column], ConnectionType.CORRIDOR, 1, 1, 0,
              ConnectionAccessibility.ACCESSIBLE, true);
        }
      }
    }
    maps.saveDraft(map);
    return new Fixture(siteId, map, nodeIds[0][0], nodeIds[rows - 1][columns - 1]);
  }

  private void publish(Fixture fixture) {
    commands.handle(new PublishMapVersionCommand(fixture.siteId(), fixture.map().id(),
        fixture.map().modelVersionId()));
  }

  private record Fixture(UUID siteId, IndoorMap map, UUID startId, UUID goalId) {}
}
