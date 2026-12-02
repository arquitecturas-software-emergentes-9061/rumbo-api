package com.uitopic.rumbo.planning.interfaces.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.uitopic.rumbo.TestcontainersConfiguration;
import com.uitopic.rumbo.iam.infrastructure.security.SiteOwnerGuard;
import com.uitopic.rumbo.planning.domain.repositories.IndoorMapRepository;
import com.uitopic.rumbo.planning.domain.model.aggregates.IndoorMap;
import com.uitopic.rumbo.planning.domain.model.entities.MapConnection;
import com.uitopic.rumbo.planning.domain.model.entities.MapNode;
import com.uitopic.rumbo.planning.domain.model.valueobjects.ConnectionType;
import com.uitopic.rumbo.planning.domain.model.valueobjects.ConnectionAccessibility;
import com.uitopic.rumbo.planning.domain.model.valueobjects.DirectoryEntryType;
import com.uitopic.rumbo.planning.domain.model.valueobjects.MapScale;
import com.uitopic.rumbo.planning.domain.model.valueobjects.NodeType;
import com.uitopic.rumbo.planning.domain.model.valueobjects.PlanCoordinateSpace;
import com.uitopic.rumbo.planning.domain.model.valueobjects.SpatialCoordinate;
import com.uitopic.rumbo.planning.domain.model.valueobjects.MapWall;
import com.uitopic.rumbo.planning.domain.model.valueobjects.MapDoor;
import com.uitopic.rumbo.planning.interfaces.rest.resources.GraphUpdateResource;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.context.annotation.Import;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** HTTP and PostgreSQL checks for reading and atomically replacing draft graphs. */
@SpringBootTest(properties = {"rumbo.planning.editing.enabled=true",
    "rumbo.planning.publication.enabled=true"})
@AutoConfigureMockMvc
@ActiveProfiles("postgres")
@Import(TestcontainersConfiguration.class)
@WithMockUser(roles = "CLINIC_ADMIN")
class IndoorMapGraphControllerIntegrationTest {

  @Autowired MockMvc mvc;
  @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
  @Autowired IndoorMapRepository store;
  @Autowired ObjectMapper json;
  @Autowired com.uitopic.rumbo.planning.domain.repositories.PublishedMapRepository publishedMaps;
  @Autowired com.uitopic.rumbo.planning.domain.services.IndoorMapCommandService commands;
  @MockitoBean SiteOwnerGuard siteOwnerGuard;

  @BeforeEach void allowFixtureSites() {
    when(siteOwnerGuard.isOwner(any(), any())).thenReturn(true);
  }

  @Test
  void validatesSavedRevisionWithoutPublishingAndReportsBeaconIssues() throws Exception {
    var map = draft(); store.saveDraft(map);
    String validation = publicationUrl(map) + "/validation";
    mvc.perform(get(validation).header("If-Match", "\"rev-0\""))
      .andExpect(status().isOk()).andExpect(header().string("ETag", "\"rev-0\""))
      .andExpect(jsonPath("$.valid").value(true)).andExpect(jsonPath("$.editRevision").value(0))
      .andExpect(jsonPath("$.issues.length()").value(0));
    assertEquals("DRAFT", store.findDraft(map.id(), map.modelVersionId()).orElseThrow().status().name());
    UUID beacon = UUID.randomUUID();
    jdbc.update("INSERT INTO positioning_beacons (id, site_id, floor_id, identifier, x, y, active) VALUES (?, ?, ?, ?, 101, 1, true)",
        beacon, map.siteId(), map.plans().getFirst().floorId(), "validation-" + beacon);
    mvc.perform(get(validation).header("If-Match", "\"rev-0\""))
      .andExpect(status().isOk()).andExpect(jsonPath("$.valid").value(false))
      .andExpect(jsonPath("$.issues[0].code").value("INVALID_BEACON_PLACEMENT"));
    mvc.perform(get(url(map))).andExpect(status().isOk()).andExpect(header().string("ETag", "\"rev-0\""));
    mvc.perform(get(validation).header("If-Match", "\"rev-1\""))
      .andExpect(status().isPreconditionFailed());
    mvc.perform(get(validation)).andExpect(status().isPreconditionRequired());
    mvc.perform(get(validation).header("If-Match", "invalid")).andExpect(status().isBadRequest());
    mvc.perform(get(validation.replace(map.siteId().toString(), UUID.randomUUID().toString()))
        .header("If-Match", "\"rev-0\""))
      .andExpect(status().isNotFound());
    when(siteOwnerGuard.isOwner(any(), any())).thenReturn(false);
    mvc.perform(get(validation).header("If-Match", "\"rev-0\""))
      .andExpect(status().isForbidden());
  }

  @Test
  @WithMockUser(roles = "PATIENT")
  void patientCannotRequestAdministrativeValidation() throws Exception {
    var map = draft(); store.saveDraft(map);
    mvc.perform(get(publicationUrl(map) + "/validation").header("If-Match", "\"rev-0\""))
      .andExpect(status().isForbidden());
  }

  @Test
  @org.springframework.security.test.context.support.WithAnonymousUser
  void anonymousCannotRequestValidation() throws Exception {
    mvc.perform(get("/api/v1/sites/" + UUID.randomUUID() + "/maps/" + UUID.randomUUID()
        + "/versions/" + UUID.randomUUID() + "/validation").header("If-Match", "\"rev-0\""))
      .andExpect(status().isUnauthorized());
  }

  @Test
  void obstaclesSurviveSaveReloadLegacyUpdatesPublicationAndSuccessorDraft() throws Exception {
    var map = draft(); store.saveDraft(map);
    var original = map.plans().getFirst();
    var obstacle = new com.uitopic.rumbo.planning.domain.model.valueobjects.MapObstacle(UUID.randomUUID(),
        original.floorId(), original.planVersionId(),
        com.uitopic.rumbo.planning.domain.model.valueobjects.MapObstacle.Kind.OBSTACLE,
        new com.uitopic.rumbo.planning.domain.services.CandidateRouteGeometry.Polygon(List.of(
          new com.uitopic.rumbo.planning.domain.services.CandidateRouteGeometry.Point(40, 40),
          new com.uitopic.rumbo.planning.domain.services.CandidateRouteGeometry.Point(60, 40),
          new com.uitopic.rumbo.planning.domain.services.CandidateRouteGeometry.Point(60, 60),
          new com.uitopic.rumbo.planning.domain.services.CandidateRouteGeometry.Point(40, 60)), List.of()));
    var update = new GraphUpdateResource(nodeInputs(map), connectionInputs(map), List.of(), List.of(), List.of(), List.of(obstacle));
    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content(json.writeValueAsString(update)))
      .andExpect(status().isOk()).andExpect(header().string("ETag", "\"rev-1\""))
      .andExpect(jsonPath("$.obstacles[0].id").value(obstacle.id().toString()));
    mvc.perform(get(url(map))).andExpect(status().isOk())
      .andExpect(jsonPath("$.obstacles[0].polygon.outer.length()").value(4));
    var legacy = new GraphUpdateResource(nodeInputs(map), connectionInputs(map), List.of());
    mvc.perform(put(url(map)).header("If-Match", "\"rev-1\"").contentType("application/json")
        .content(json.writeValueAsString(legacy)))
      .andExpect(status().isOk()).andExpect(jsonPath("$.obstacles.length()").value(1));
    var moved = new ArrayList<>(nodeInputs(map)); var target = moved.get(1);
    moved.set(1, new GraphUpdateResource.NodeInputResource(target.id(), target.floorId(), target.planVersionId(), 90.0, 90.0, target.type()));
    var crossing = new GraphUpdateResource(moved, connectionInputs(map), List.of());
    mvc.perform(put(url(map)).header("If-Match", "\"rev-2\"").contentType("application/json")
        .content(json.writeValueAsString(crossing)))
      .andExpect(status().isUnprocessableEntity())
      .andExpect(jsonPath("$.issues[0].code").value("CONNECTION_CROSSES_OBSTACLE"));
    mvc.perform(get(url(map))).andExpect(status().isOk()).andExpect(header().string("ETag", "\"rev-2\""))
      .andExpect(jsonPath("$.obstacles.length()").value(1));
    mvc.perform(patch(publicationUrl(map)).header("If-Match", "\"rev-2\"")
        .contentType("application/merge-patch+json").content("{\"status\":\"PUBLISHED\"}"))
      .andExpect(status().isOk());
    var published = publishedMaps.findBySite(map.siteId()).orElseThrow();
    assertEquals(List.of(obstacle), published.obstacles());
    var next = commands.handle(new com.uitopic.rumbo.planning.domain.model.commands.CreateDraftMapVersionCommand(
        map.siteId(), map.id(), map.modelVersionId()));
    assertEquals(List.of(obstacle), store.findDraft(map.id(), next.modelVersionId()).orElseThrow().obstacles());
    var clear = new GraphUpdateResource(nodeInputs(next), connectionInputs(next), List.of(), List.of(), List.of(), List.of());
    mvc.perform(put(url(next)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content(json.writeValueAsString(clear)))
      .andExpect(status().isOk()).andExpect(jsonPath("$.obstacles.length()").value(0));
    assertEquals(List.of(obstacle), publishedMaps.findBySite(map.siteId()).orElseThrow().obstacles());
  }

  @Test
  void openApiExposesTheReadOnlyRevisionBoundAssessment() throws Exception {
    mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
      .andExpect(jsonPath("$.paths['/api/v1/sites/{siteId}/maps/{mapId}/versions/{versionId}/validation'].get.responses['200']").exists());
  }

  @Test
  void stalePublicationDoesNotChangeTheDraft() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    mvc.perform(patch(publicationUrl(map)).header("If-Match", "\"rev-1\"")
        .contentType("application/merge-patch+json").content("{\"status\":\"PUBLISHED\"}"))
      .andExpect(status().isPreconditionFailed());
    mvc.perform(get(url(map))).andExpect(status().isOk()).andExpect(header().string("ETag", "\"rev-0\""));
  }

  @Test
  void activeBeaconOutsideDraftBlocksPublicationUntilItIsDeactivated() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    UUID beacon = UUID.randomUUID();
    jdbc.update("INSERT INTO positioning_beacons (id, site_id, floor_id, identifier, x, y, active) VALUES (?, ?, ?, ?, 101, 1, true)",
        beacon, map.siteId(), map.plans().getFirst().floorId(), "publication-" + beacon);
    mvc.perform(patch(publicationUrl(map)).header("If-Match", "\"rev-0\"")
        .contentType("application/merge-patch+json").content("{\"status\":\"PUBLISHED\"}"))
      .andExpect(status().isUnprocessableEntity())
      .andExpect(jsonPath("$.issues[0].code").value("INVALID_BEACON_PLACEMENT"))
      .andExpect(jsonPath("$.issues[0].elementId").value(beacon.toString()));
    mvc.perform(get(url(map))).andExpect(status().isOk()).andExpect(header().string("ETag", "\"rev-0\""));
    jdbc.update("UPDATE positioning_beacons SET active = false WHERE id = ?", beacon);
    mvc.perform(patch(publicationUrl(map)).header("If-Match", "\"rev-0\"")
        .contentType("application/merge-patch+json").content("{\"status\":\"PUBLISHED\"}"))
      .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PUBLISHED"));
  }

  private String publicationUrl(IndoorMap map) {
    return "/api/v1/sites/" + map.siteId() + "/maps/" + map.id() + "/versions/" + map.modelVersionId();
  }

  @Test
  void rejectsWallOverlappingLinkWithoutChangingStoredDraftOrEtag() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    var plan = map.plans().getFirst();
    UUID wall = UUID.randomUUID();
    var update = new GraphUpdateResource(nodeInputs(map), connectionInputs(map), List.of(),
        List.of(new GraphUpdateResource.WallInputResource(wall, plan.floorId(), plan.planVersionId(),
            0.0, 1.0, 5.0, 1.0)), List.of());
    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"")
        .contentType("application/json").content(json.writeValueAsString(update)))
      .andExpect(status().isUnprocessableEntity())
      .andExpect(jsonPath("$.code").value("INVALID_MAP_GRAPH"))
      .andExpect(jsonPath("$.issues[0].code").value("CONNECTION_CROSSES_WALL"));
    mvc.perform(get(url(map))).andExpect(status().isOk())
      .andExpect(header().string("ETag", "\"rev-0\""))
      .andExpect(jsonPath("$.connections.length()").value(1))
      .andExpect(jsonPath("$.walls.length()").value(0));
  }

  @Test
  void savesWallsAndDoorsUnderTheDraftEtagAndReadsThemBack() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    UUID floor = map.plans().getFirst().floorId(), plan = map.plans().getFirst().planVersionId();
    UUID wall = UUID.randomUUID(), door = UUID.randomUUID();
    GraphUpdateResource update = new GraphUpdateResource(nodeInputs(map), connectionInputs(map),
        List.of(), List.of(new GraphUpdateResource.WallInputResource(wall, floor, plan,
            50.0, 0.0, 50.0, 100.0)),
        List.of(new GraphUpdateResource.DoorInputResource(door, wall, .4, .6)));
    String url = "/api/v1/sites/" + map.siteId() + "/maps/" + map.id()
        + "/versions/" + map.modelVersionId() + "/graph";
    mvc.perform(put(url).header("If-Match", "\"rev-0\"")
        .contentType("application/json").content(json.writeValueAsString(update)))
      .andExpect(status().isOk()).andExpect(header().string("ETag", "\"rev-1\""))
      .andExpect(jsonPath("$.walls[0].id").value(wall.toString()))
      .andExpect(jsonPath("$.doors[0].wallId").value(wall.toString()));
    mvc.perform(get(url)).andExpect(status().isOk())
      .andExpect(jsonPath("$.doors[0].id").value(door.toString()));
  }

  @Test
  void savesAndReloadsAllVerticalTypesAndAccessibilityWithoutLosingTheExistingGraph() throws Exception {
    IndoorMap map = draft();
    UUID otherFloor = UUID.randomUUID(), otherPlan = UUID.randomUUID();
    PlanCoordinateSpace space = new PlanCoordinateSpace(otherFloor, otherPlan, 100, 100);
    map.addPlan(space);
    map.setScale(new MapScale(otherFloor, otherPlan, .25));
    UUID wall = UUID.randomUUID(), door = UUID.randomUUID();
    UUID otherWall = UUID.randomUUID(), otherDoor = UUID.randomUUID();
    map.addWall(new MapWall(wall, map.plans().getFirst().floorId(),
        map.plans().getFirst().planVersionId(), 50, 0, 50, 100));
    map.addDoor(new MapDoor(door, wall, .4, .6));
    map.addWall(new MapWall(otherWall, otherFloor, otherPlan, 80, 0, 80, 100));
    map.addDoor(new MapDoor(otherDoor, otherWall, .2, .3));
    var nodes = new ArrayList<>(nodeInputs(map));
    var connections = new ArrayList<>(connectionInputs(map));
    ConnectionType[] types = {ConnectionType.ELEVATOR, ConnectionType.STAIRS, ConnectionType.RAMP};
    ConnectionAccessibility[] access = {ConnectionAccessibility.UNKNOWN,
        ConnectionAccessibility.ACCESSIBLE, ConnectionAccessibility.INACCESSIBLE};
    for (int i = 0; i < types.length; i++) {
      UUID remote = UUID.randomUUID();
      nodes.add(new GraphUpdateResource.NodeInputResource(remote, otherFloor, otherPlan,
          2.0 + i, 2.0, NodeType.VERTICAL_LINK));
      connections.add(new GraphUpdateResource.ConnectionInputResource(UUID.randomUUID(),
          map.nodes().getFirst().id(), remote, types[i], 4.0 + i, 6.0 + i,
          2.0 + i, access[i], true));
    }
    store.saveDraft(map);
    var update = new GraphUpdateResource(nodes, connections, List.of(),
        List.of(new GraphUpdateResource.WallInputResource(wall, map.plans().getFirst().floorId(),
            map.plans().getFirst().planVersionId(), 50.0, 0.0, 50.0, 100.0),
            new GraphUpdateResource.WallInputResource(otherWall, otherFloor, otherPlan,
                80.0, 0.0, 80.0, 100.0)),
        List.of(new GraphUpdateResource.DoorInputResource(door, wall, .4, .6),
            new GraphUpdateResource.DoorInputResource(otherDoor, otherWall, .2, .3)));
    String body = json.writeValueAsString(update);
    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content(body)).andExpect(status().isOk()).andExpect(header().string("ETag", "\"rev-1\""))
        .andExpect(jsonPath("$.connections.length()").value(4));
    String reloaded = mvc.perform(get(url(map))).andExpect(status().isOk())
        .andExpect(jsonPath("$.walls.length()").value(2))
        .andExpect(jsonPath("$.doors.length()").value(2))
        .andExpect(jsonPath("$.nodes.length()").value(5))
        .andReturn().getResponse().getContentAsString();
    JsonNode savedConnections = json.readTree(reloaded).path("connections");
    assertTrue(savedConnections.isArray());
    assertEquals(4, savedConnections.size());
    for (int i = 0; i < types.length; i++) {
      boolean found = false;
      for (JsonNode saved : savedConnections) {
        if (saved.path("type").asText().equals(types[i].name())
            && saved.path("accessibility").asText().equals(access[i].name())
            && saved.path("verticalPenalty").asDouble() == 2.0 + i
            && saved.path("distanceMeters").asDouble() == 4.0 + i
            && saved.path("weight").asDouble() == 6.0 + i) found = true;
      }
      assertTrue(found, "The saved connector must retain its type, mobility class and costs");
    }
    assertTrue(savedConnections.toString().contains("CORRIDOR"));
    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content(body)).andExpect(status().isPreconditionFailed());
    assertEquals(4, store.findDraft(map.id(), map.modelVersionId()).orElseThrow().connections().size());
  }

  @Test
  void discoversOnlyTheOwnedSitesCurrentDraftAndItsRevision() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    String discovery = "/api/v1/sites/" + map.siteId() + "/maps/draft/graph";
    mvc.perform(get(discovery)).andExpect(status().isOk())
      .andExpect(header().string("ETag", "\"rev-0\""))
      .andExpect(jsonPath("$.mapId").value(map.id().toString()))
      .andExpect(jsonPath("$.modelVersionId").value(map.modelVersionId().toString()))
      .andExpect(jsonPath("$.nodes.length()").value(map.nodes().size()));
    mvc.perform(get("/api/v1/sites/" + UUID.randomUUID() + "/maps/draft/graph"))
      .andExpect(status().isNotFound());
    when(siteOwnerGuard.isOwner(any(), any())).thenReturn(false);
    mvc.perform(get(discovery)).andExpect(status().isForbidden());
  }

  @Test
  void readsAndReplacesGraphWithoutLosingPlanOrScale() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    UUID accessId = map.nodes().get(0).id();
    UUID destinationId = map.nodes().get(1).id();
    UUID floorId = map.nodes().get(0).position().floorId();
    UUID planVersionId = map.nodes().get(0).position().planVersionId();
    UUID connectionId = UUID.randomUUID();

    GraphUpdateResource update = new GraphUpdateResource(List.of(
        new GraphUpdateResource.NodeInputResource(accessId, floorId, planVersionId,
            5.0, 6.0, NodeType.ACCESS),
        new GraphUpdateResource.NodeInputResource(destinationId, floorId, planVersionId,
            20.0, 6.0, NodeType.DESTINATION)),
        List.of(new GraphUpdateResource.ConnectionInputResource(connectionId, accessId,
            destinationId, ConnectionType.CORRIDOR, 3.75, 5.0, true)), List.of());

    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content(json.writeValueAsString(update)))
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"rev-1\""))
        .andExpect(jsonPath("$.status").value("DRAFT"))
        .andExpect(jsonPath("$.plans[0].metersPerUnit").value(0.25))
        .andExpect(jsonPath("$.connections[0].verticalPenalty").value(0.0))
        .andExpect(jsonPath("$.connections[0].accessibility").value("UNKNOWN"))
        .andExpect(jsonPath("$.connections[0].id").value(connectionId.toString()));

    mvc.perform(get(url(map))).andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"rev-1\""))
        .andExpect(jsonPath("$.nodes.length()").value(2))
        .andExpect(jsonPath("$.connections[0].weight").value(5.0));
    IndoorMap reloaded = store.findDraft(map.id(), map.modelVersionId()).orElseThrow();
    assertEquals(map.plans(), reloaded.plans());
    assertEquals(map.scales(), reloaded.scales());
    assertEquals(connectionId, reloaded.connections().getFirst().id());
    assertEquals(5.0, reloaded.nodes().stream().filter(node -> node.id().equals(accessId))
        .findFirst().orElseThrow().position().x());
    assertEquals(20.0, reloaded.nodes().stream().filter(node -> node.id().equals(destinationId))
        .findFirst().orElseThrow().position().x());
  }

  @Test
  void replacesAndReloadsDirectoryEntriesWithTheDraftGraph() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    UUID entryId = UUID.randomUUID();
    UUID destinationNodeId = map.nodes().stream()
        .filter(node -> node.type() == NodeType.DESTINATION).findFirst().orElseThrow().id();
    GraphUpdateResource update = new GraphUpdateResource(nodeInputs(map), connectionInputs(map),
        List.of(new GraphUpdateResource.DestinationInputResource(entryId, destinationNodeId,
            DirectoryEntryType.DOCTOR, "Dra. Núñez", "Cardiología")));

    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content(json.writeValueAsString(update)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.destinations[0].id").value(entryId.toString()))
        .andExpect(jsonPath("$.destinations[0].type").value("DOCTOR"));
    mvc.perform(get(url(map))).andExpect(status().isOk())
        .andExpect(jsonPath("$.destinations[0].nodeId").value(destinationNodeId.toString()));
  }

  @Test
  void omittedDestinationsCannotDeleteExistingEntriesButExplicitEmptyListCan() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    UUID destinationNodeId = map.nodes().getLast().id();
    GraphUpdateResource withDestination = new GraphUpdateResource(nodeInputs(map),
        connectionInputs(map), List.of(new GraphUpdateResource.DestinationInputResource(
            UUID.randomUUID(), destinationNodeId, DirectoryEntryType.SERVICE, "Farmacia", null)));
    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"")
        .contentType("application/json").content(json.writeValueAsString(withDestination)))
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"rev-1\""));

    mvc.perform(put(url(map)).header("If-Match", "\"rev-1\"")
        .contentType("application/json")
        .content("{\"nodes\":[],\"connections\":[]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    mvc.perform(get(url(map))).andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"rev-1\""))
        .andExpect(jsonPath("$.destinations[0].name").value("Farmacia"));

    GraphUpdateResource clearDestinations = new GraphUpdateResource(nodeInputs(map),
        connectionInputs(map), List.of());
    mvc.perform(put(url(map)).header("If-Match", "\"rev-1\"")
        .contentType("application/json").content(json.writeValueAsString(clearDestinations)))
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"rev-2\""))
        .andExpect(jsonPath("$.destinations.length()").value(0));
  }

  @Test
  void requiresCurrentGraphEtagBeforeReplacing() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    GraphUpdateResource update = new GraphUpdateResource(nodeInputs(map),
        connectionInputs(map), List.of());
    String body = json.writeValueAsString(update);
    mvc.perform(get(url(map))).andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"rev-0\""));
    mvc.perform(put(url(map)).contentType("application/json").content(body))
        .andExpect(status().is(428))
        .andExpect(jsonPath("$.code").value("PRECONDITION_REQUIRED"));
    mvc.perform(put(url(map)).header("If-Match", "0")
        .contentType("application/json").content(body))
        .andExpect(status().isBadRequest());
    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"")
        .contentType("application/json").content(body))
        .andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"rev-1\""));
    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"")
        .contentType("application/json").content(body))
        .andExpect(status().isPreconditionFailed())
        .andExpect(jsonPath("$.code").value("STALE_DRAFT_GRAPH"));
    mvc.perform(get(url(map))).andExpect(status().isOk())
        .andExpect(header().string("ETag", "\"rev-1\""))
        .andExpect(jsonPath("$.connections.length()").value(1));
  }

  @Test
  void simultaneousEditorsCannotOverwriteEachOther() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    var access = nodeInputs(map).getFirst();
    var destination = nodeInputs(map).getLast();
    String firstBody = json.writeValueAsString(new GraphUpdateResource(List.of(
        new GraphUpdateResource.NodeInputResource(access.id(), access.floorId(),
            access.planVersionId(), 5.0, access.y(), access.type()), destination),
        connectionInputs(map), List.of()));
    String secondBody = json.writeValueAsString(new GraphUpdateResource(List.of(
        new GraphUpdateResource.NodeInputResource(access.id(), access.floorId(),
            access.planVersionId(), 6.0, access.y(), access.type()), destination),
        connectionInputs(map), List.of()));
    CountDownLatch start = new CountDownLatch(1);
    var securityContext = SecurityContextHolder.getContext();
    try (var workers = Executors.newFixedThreadPool(2)) {
      var first = workers.submit(() -> {
        SecurityContextHolder.setContext(securityContext);
        try {
          start.await();
          return mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"")
              .contentType("application/json").content(firstBody))
              .andReturn().getResponse().getStatus();
        } finally {
          SecurityContextHolder.clearContext();
        }
      });
      var second = workers.submit(() -> {
        SecurityContextHolder.setContext(securityContext);
        try {
          start.await();
          return mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"")
              .contentType("application/json").content(secondBody))
              .andReturn().getResponse().getStatus();
        } finally {
          SecurityContextHolder.clearContext();
        }
      });
      start.countDown();
      List<Integer> statuses = List.of(first.get(10, TimeUnit.SECONDS),
          second.get(10, TimeUnit.SECONDS)).stream().sorted().toList();
      assertEquals(List.of(200, 412), statuses);
    }
    IndoorMap reloaded = store.findDraft(map.id(), map.modelVersionId()).orElseThrow();
    assertEquals(1, reloaded.editRevision());
    double x = reloaded.nodes().stream().filter(node -> node.id().equals(access.id()))
        .findFirst().orElseThrow().position().x();
    assertTrue(x == 5.0 || x == 6.0);
  }

  @Test
  void persistsExplicitAccessibilityAndDefaultsOlderRequestsToUnknown() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    var connection = map.connections().getFirst();
    GraphUpdateResource update = new GraphUpdateResource(nodeInputs(map), List.of(
        new GraphUpdateResource.ConnectionInputResource(connection.id(),
            connection.sourceNodeId(), connection.targetNodeId(), connection.type(),
            connection.distanceMeters(), connection.weight(), 0.0,
            ConnectionAccessibility.ACCESSIBLE, connection.bidirectional())), List.of());

    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content(json.writeValueAsString(update)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.connections[0].accessibility").value("ACCESSIBLE"));
    mvc.perform(get(url(map))).andExpect(status().isOk())
        .andExpect(jsonPath("$.connections[0].accessibility").value("ACCESSIBLE"));
    assertEquals(ConnectionAccessibility.ACCESSIBLE,
        store.findDraft(map.id(), map.modelVersionId()).orElseThrow()
            .connections().getFirst().accessibility());
  }

  @Test
  void rejectsDirectoryEntryWithoutADestinationNodeAndKeepsDraft() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    UUID entryId = UUID.randomUUID();
    GraphUpdateResource update = new GraphUpdateResource(nodeInputs(map), connectionInputs(map),
        List.of(new GraphUpdateResource.DestinationInputResource(entryId, UUID.randomUUID(),
            DirectoryEntryType.SERVICE, "Farmacia", null)));

    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content(json.writeValueAsString(update)))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.issues[0].elementType").value("DESTINATION"))
        .andExpect(jsonPath("$.issues[0].code").value("MISSING_DESTINATION_NODE"))
        .andExpect(jsonPath("$.issues[0].elementId").value(entryId.toString()));
    assertEquals(0, store.findDraft(map.id(), map.modelVersionId()).orElseThrow()
        .destinations().size());
  }

  @Test
  void invalidConnectionReturnsItsIdAndPreservesStoredGraph() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    UUID connectionId = UUID.randomUUID();
    UUID unknownNodeId = UUID.randomUUID();
    GraphUpdateResource update = new GraphUpdateResource(nodeInputs(map), List.of(
        new GraphUpdateResource.ConnectionInputResource(connectionId,
            map.nodes().getFirst().id(), unknownNodeId, ConnectionType.CORRIDOR,
            1.0, 2.0, true)), List.of());

    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content(json.writeValueAsString(update)))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("INVALID_MAP_GRAPH"))
        .andExpect(jsonPath("$.issues[0].code").value("MISSING_TARGET_NODE"))
        .andExpect(jsonPath("$.issues[0].elementId").value(connectionId.toString()));
    assertEquals(map.connections().getFirst().id(),
        store.findDraft(map.id(), map.modelVersionId()).orElseThrow().connections().getFirst().id());
  }

  @Test
  void rejectsPenaltyOnSameFloorAndKeepsTheStoredGraph() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    var connection = map.connections().getFirst();
    GraphUpdateResource update = new GraphUpdateResource(nodeInputs(map), List.of(
        new GraphUpdateResource.ConnectionInputResource(connection.id(),
            connection.sourceNodeId(), connection.targetNodeId(), connection.type(),
            connection.distanceMeters(), connection.weight(), 3.0,
            connection.bidirectional())), List.of());

    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content(json.writeValueAsString(update)))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.issues[0].code").value("INVALID_CONNECTION_DATA"))
        .andExpect(jsonPath("$.issues[0].elementId").value(connection.id().toString()));
    assertEquals(0, store.findDraft(map.id(), map.modelVersionId()).orElseThrow()
        .connections().getFirst().verticalPenalty());
  }

  @Test
  void outOfBoundsNodeReturnsItsIdAndPreservesStoredGraph() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    GraphUpdateResource.NodeInputResource original = nodeInputs(map).getFirst();
    GraphUpdateResource update = new GraphUpdateResource(List.of(
        new GraphUpdateResource.NodeInputResource(original.id(), original.floorId(),
            original.planVersionId(), 1000.0, original.y(), original.type()),
        nodeInputs(map).get(1)), List.of(), List.of());

    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content(json.writeValueAsString(update)))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.issues[0].code").value("INVALID_NODE_DATA"))
        .andExpect(jsonPath("$.issues[0].elementId").value(original.id().toString()));
    assertEquals(1.0, store.findDraft(map.id(), map.modelVersionId()).orElseThrow().nodes()
        .stream().filter(node -> node.id().equals(original.id()))
        .findFirst().orElseThrow().position().x());
  }

  @Test
  void rejectsWrongSiteMalformedBodyAndEditsAfterPublication() throws Exception {
    IndoorMap map = draft();
    store.saveDraft(map);
    GraphUpdateResource update = new GraphUpdateResource(nodeInputs(map),
        connectionInputs(map), List.of());
    mvc.perform(get(url(UUID.randomUUID(), map.id(), map.modelVersionId())))
        .andExpect(status().isNotFound());
    mvc.perform(put(url(UUID.randomUUID(), map.id(), map.modelVersionId()))
        .header("If-Match", "\"rev-0\"")
        .contentType("application/json").content(json.writeValueAsString(update)))
        .andExpect(status().isNotFound());
    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content("{\"nodes\":[],\"connections\":[{}]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    mvc.perform(patch(url(map).replace("/graph", ""))
        .contentType("application/merge-patch+json")
        .content("{\"status\":\"PUBLISHED\"}"))
        .andExpect(status().isOk());
    mvc.perform(put(url(map)).header("If-Match", "\"rev-0\"").contentType("application/json")
        .content(json.writeValueAsString(update)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("MAP_VERSION_STATE_CONFLICT"));
    mvc.perform(get(url(map))).andExpect(status().isNotFound());
  }

  private List<GraphUpdateResource.NodeInputResource> nodeInputs(IndoorMap map) {
    return map.nodes().stream().map(node -> new GraphUpdateResource.NodeInputResource(
        node.id(), node.position().floorId(), node.position().planVersionId(),
        node.position().x(), node.position().y(), node.type())).toList();
  }

  private List<GraphUpdateResource.ConnectionInputResource> connectionInputs(IndoorMap map) {
    return map.connections().stream().map(connection ->
        new GraphUpdateResource.ConnectionInputResource(connection.id(), connection.sourceNodeId(),
            connection.targetNodeId(), connection.type(), connection.distanceMeters(),
            connection.weight(), connection.bidirectional())).toList();
  }

  private String url(IndoorMap map) {
    return url(map.siteId(), map.id(), map.modelVersionId());
  }

  private String url(UUID siteId, UUID mapId, UUID versionId) {
    return "/api/v1/sites/" + siteId + "/maps/" + mapId + "/versions/" + versionId + "/graph";
  }

  private IndoorMap draft() {
    UUID versionId = UUID.randomUUID();
    IndoorMap map = new IndoorMap(UUID.randomUUID(), UUID.randomUUID(), versionId);
    com.uitopic.rumbo.subscriptions.SubscriptionTestSeeds.enterpriseSite(jdbc, map.siteId());
    UUID floorId = UUID.randomUUID();
    UUID planVersionId = UUID.randomUUID();
    PlanCoordinateSpace space = new PlanCoordinateSpace(floorId, planVersionId, 100, 100);
    map.addPlan(space);
    map.setScale(new MapScale(floorId, planVersionId, 0.25));
    MapNode access = new MapNode(UUID.randomUUID(), versionId,
        new SpatialCoordinate(floorId, planVersionId, 1, 1), NodeType.ACCESS, space);
    MapNode destination = new MapNode(UUID.randomUUID(), versionId,
        new SpatialCoordinate(floorId, planVersionId, 2, 1), NodeType.DESTINATION, space);
    map.addNode(access);
    map.addNode(destination);
    map.addConnection(new MapConnection(UUID.randomUUID(), versionId,
        access.id(), destination.id(), ConnectionType.CORRIDOR, 1, 1, true));
    return map;
  }
}
