package com.uitopic.rumbo.planning.domain.model.valueobjects;

import com.uitopic.rumbo.planning.domain.services.CandidateRouteGeometry;
import com.uitopic.rumbo.planning.domain.services.CandidateRouteGeometry.Point;
import com.uitopic.rumbo.planning.domain.services.CandidateRouteGeometry.Polygon;
import com.uitopic.rumbo.planning.domain.services.CandidateRouteGeometry.Segment;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** A solid barrier in one versioned floor-plan coordinate space. Holes remain traversable. */
public record MapObstacle(UUID id, UUID floorId, UUID planVersionId, Kind kind, Polygon polygon) {
  public enum Kind { OBSTACLE, WINDOW }

  public MapObstacle {
    Objects.requireNonNull(id, "Obstacle ID is required");
    Objects.requireNonNull(floorId, "Floor is required");
    Objects.requireNonNull(planVersionId, "Plan version is required");
    Objects.requireNonNull(kind, "Barrier kind is required");
    Objects.requireNonNull(polygon, "Polygon is required");
    if (polygon.holes().size() > 64 || polygon.outer().size()
        + polygon.holes().stream().mapToInt(List::size).sum() > 16384) throw new IllegalArgumentException("Too many polygon holes");
    polygon = new Polygon(ring(polygon.outer()), polygon.holes().stream().map(MapObstacle::ring).toList());
    for (int i = 0; i < polygon.holes().size(); i++) {
      var hole = polygon.holes().get(i);
      if (!CandidateRouteGeometry.contains(new Polygon(polygon.outer(), List.of()), hole.getFirst())
          || ringsTouch(polygon.outer(), hole)) throw new IllegalArgumentException("Hole is outside its polygon");
      for (int j = 0; j < i; j++) {
        var other = polygon.holes().get(j);
        if (ringsTouch(hole, other)
            || CandidateRouteGeometry.contains(new Polygon(other, List.of()), hole.getFirst())
            || CandidateRouteGeometry.contains(new Polygon(hole, List.of()), other.getFirst())) {
          throw new IllegalArgumentException("Polygon holes overlap");
        }
      }
    }
  }

  private static List<Point> ring(List<Point> input) {
    var points = List.copyOf(input);
    if (points.size() > 1 && points.getFirst().equals(points.getLast())) points = points.subList(0, points.size() - 1);
    if (points.size() < 3 || points.size() > 4096
        || points.stream().anyMatch(p -> !Double.isFinite(p.x()) || !Double.isFinite(p.y()))) {
      throw new IllegalArgumentException("A polygon ring needs 3 to 4096 finite points");
    }
    double area = 0;
    for (int i = 0; i < points.size(); i++) {
      Point a = points.get(i), b = points.get((i + 1) % points.size());
      if (a.equals(b)) throw new IllegalArgumentException("Polygon has an empty edge");
      area += a.x() * b.y() - b.x() * a.y();
      for (int j = i + 2; j < points.size(); j++) {
        if (i == 0 && j == points.size() - 1) continue;
        if (touches(a, b, points.get(j), points.get((j + 1) % points.size()))) {
          throw new IllegalArgumentException("Polygon intersects itself");
        }
      }
    }
    if (Math.abs(area) < 1e-6) throw new IllegalArgumentException("Polygon has no area");
    return List.copyOf(points);
  }

  private static boolean ringsTouch(List<Point> first, List<Point> second) {
    for (int i = 0; i < first.size(); i++) for (int j = 0; j < second.size(); j++) {
      if (touches(first.get(i), first.get((i + 1) % first.size()),
          second.get(j), second.get((j + 1) % second.size()))) return true;
    }
    return false;
  }

  private static boolean touches(Point a, Point b, Point c, Point d) {
    if (Math.max(a.x(), b.x()) < Math.min(c.x(), d.x()) || Math.max(c.x(), d.x()) < Math.min(a.x(), b.x())
        || Math.max(a.y(), b.y()) < Math.min(c.y(), d.y()) || Math.max(c.y(), d.y()) < Math.min(a.y(), b.y())) return false;
    return CandidateRouteGeometry.touches(new Segment(a, b), new Segment(c, d)) || a.equals(c) || a.equals(d) || b.equals(c) || b.equals(d);
  }
}
