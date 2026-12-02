package com.uitopic.rumbo.planning.domain.model.aggregates;

import static org.junit.jupiter.api.Assertions.*;
import com.uitopic.rumbo.planning.domain.exceptions.InvalidMapGraphException;
import com.uitopic.rumbo.planning.domain.exceptions.MapPublicationRejectedException;
import com.uitopic.rumbo.planning.domain.model.valueobjects.*;
import com.uitopic.rumbo.planning.domain.services.CandidateRouteGeometry.Point;
import com.uitopic.rumbo.planning.domain.services.CandidateRouteGeometry.Polygon;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MapObstacleTest {
  private final UUID floor = UUID.randomUUID(), plan = UUID.randomUUID();
  private IndoorMap map(double ax, double ay, double bx, double by) {
    var map = new IndoorMap(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    map.addPlan(new PlanCoordinateSpace(floor, plan, 100, 100));
    map.setScale(new MapScale(floor, plan, 1));
    map.addNode(UUID.randomUUID(), floor, plan, ax, ay, NodeType.ACCESS);
    map.addNode(UUID.randomUUID(), floor, plan, bx, by, NodeType.DESTINATION);
    return map;
  }
  private List<Point> box(double from, double to) {
    return List.of(new Point(from, from), new Point(to, from), new Point(to, to), new Point(from, to));
  }
  private MapObstacle obstacle(Polygon polygon) {
    return new MapObstacle(UUID.randomUUID(), floor, plan, MapObstacle.Kind.OBSTACLE, polygon);
  }
  private void link(IndoorMap map) {
    map.addConnection(UUID.randomUUID(), map.nodes().get(0).id(), map.nodes().get(1).id(),
        ConnectionType.CORRIDOR, 60, 60, true);
  }

  @Test void rejectsCrossingAndFullyContainedLinksInEitherDirection() {
    for (double[] line : new double[][] {{10, 50, 90, 50}, {90, 50, 10, 50}, {45, 45, 55, 55}, {40, 40, 60, 40}}) {
      var map = map(line[0], line[1], line[2], line[3]);
      map.addObstacle(obstacle(new Polygon(box(40, 60), List.of())));
      var error = assertThrows(InvalidMapGraphException.class, () -> link(map));
      assertEquals(GraphIssueCode.CONNECTION_CROSSES_OBSTACLE, error.issue().code());
      assertTrue(map.connections().isEmpty());
    }
  }

  @Test void permitsFreePathsAndPathsWhollyInsideAHole() {
    var map = map(45, 45, 55, 55);
    map.addObstacle(obstacle(new Polygon(box(20, 80), List.of(box(40, 60)))));
    assertDoesNotThrow(() -> link(map));
    var outside = map(10, 10, 90, 10);
    outside.addObstacle(obstacle(new Polygon(box(40, 60), List.of())));
    assertDoesNotThrow(() -> link(outside));
  }

  @Test void rechecksObstaclesAddedAfterLinksBeforePublishing() {
    var map = map(10, 50, 90, 50);
    link(map);
    assertTrue(map.validateForPublication().isValid());
    map.addObstacle(obstacle(new Polygon(box(40, 60), List.of())));
    assertEquals(GraphIssueCode.CONNECTION_CROSSES_OBSTACLE, map.validateForPublication().issues().getFirst().code());
    assertThrows(MapPublicationRejectedException.class, map::publish);
    assertEquals(MapVersionStatus.DRAFT, map.status());
  }

  @Test void rejectsWrongPlanOutOfBoundsAndDuplicateObstacles() {
    var map = map(10, 10, 90, 10);
    assertThrows(InvalidMapGraphException.class, () -> map.addObstacle(obstacle(new Polygon(box(80, 110), List.of()))));
    assertThrows(InvalidMapGraphException.class, () -> map.addObstacle(new MapObstacle(UUID.randomUUID(),
        UUID.randomUUID(), plan, MapObstacle.Kind.WINDOW, new Polygon(box(40, 60), List.of()))));
    var obstacle = obstacle(new Polygon(box(40, 60), List.of()));
    map.addObstacle(obstacle);
    assertThrows(InvalidMapGraphException.class, () -> map.addObstacle(obstacle));
  }

  @Test void rejectsMalformedSelfIntersectingAndInvalidHolePolygons() {
    assertThrows(IllegalArgumentException.class, () -> obstacle(new Polygon(List.of(new Point(1, 1)), List.of())));
    assertThrows(IllegalArgumentException.class, () -> obstacle(new Polygon(List.of(
        new Point(0, 0), new Point(10, 10), new Point(0, 10), new Point(10, 0)), List.of())));
    assertThrows(IllegalArgumentException.class, () -> obstacle(new Polygon(box(40, 60), List.of(box(10, 20)))));
    assertThrows(IllegalArgumentException.class, () -> obstacle(new Polygon(box(0, 100), List.of(box(10, 50), box(40, 60)))));
    assertThrows(IllegalArgumentException.class, () -> obstacle(new Polygon(List.of(
        new Point(Double.NaN, 0), new Point(10, 10), new Point(0, 10)), List.of())));
  }

  @Test void preservesObstaclesWhenCloningAnOfficialVersion() {
    var map = map(10, 10, 90, 10);
    var barrier = obstacle(new Polygon(box(40, 60), List.of()));
    map.addObstacle(barrier); link(map);
    var snapshot = new PublishedMapSnapshot(map.siteId(), map.id(), map.modelVersionId(),
        List.of(new PublishedMapSnapshot.Plan(floor, plan, 100, 100, 1)),
        map.nodes().stream().map(n -> new PublishedMapSnapshot.Node(n.id(), floor, plan,
            n.position().x(), n.position().y(), n.type())).toList(),
        map.connections().stream().map(c -> new PublishedMapSnapshot.Connection(c.id(), c.sourceNodeId(),
            c.targetNodeId(), c.type(), c.distanceMeters(), c.weight(), c.verticalPenalty(), c.accessibility(), c.bidirectional())).toList(),
        List.of(), List.of(), List.of(), List.of(barrier));
    assertEquals(List.of(barrier), IndoorMap.draftFromPublished(snapshot, UUID.randomUUID()).obstacles());
  }
}
