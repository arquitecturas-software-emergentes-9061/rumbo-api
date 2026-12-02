package com.uitopic.rumbo.planning.infrastructure.persistence.jpa;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.uitopic.rumbo.planning.domain.model.valueobjects.MapObstacle;
import com.uitopic.rumbo.planning.domain.services.CandidateRouteGeometry.Polygon;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** JSON encoding belongs to the PostgreSQL adapter, never to the domain. */
@Component
@Profile("postgres")
public class MapObstaclePersistence {
  private final ObjectMapper json;
  public MapObstaclePersistence(ObjectMapper json) { this.json = json; }

  public List<MapObstacle> read(EntityManager em, UUID versionId) {
    List<MapObstacle> result = new ArrayList<>();
    for (Object raw : em.createNativeQuery("SELECT id, floor_id, plan_version_id, kind, CAST(polygon AS text) "
        + "FROM map_obstacles WHERE model_version_id = :versionId ORDER BY id")
        .setParameter("versionId", versionId).getResultList()) {
      Object[] row = (Object[]) raw;
      try {
        result.add(new MapObstacle((UUID) row[0], (UUID) row[1], (UUID) row[2],
            MapObstacle.Kind.valueOf((String) row[3]), json.readValue((String) row[4], Polygon.class)));
      } catch (JsonProcessingException error) {
        throw new IllegalStateException("Stored obstacle polygon cannot be read", error);
      }
    }
    return List.copyOf(result);
  }

  public void write(EntityManager em, UUID versionId, List<MapObstacle> obstacles) {
    for (MapObstacle obstacle : obstacles) {
      try {
        em.createNativeQuery("INSERT INTO map_obstacles (id, model_version_id, floor_id, plan_version_id, kind, polygon) "
            + "VALUES (:id, :versionId, :floorId, :planId, :kind, CAST(:polygon AS jsonb))")
            .setParameter("id", obstacle.id()).setParameter("versionId", versionId)
            .setParameter("floorId", obstacle.floorId()).setParameter("planId", obstacle.planVersionId())
            .setParameter("kind", obstacle.kind().name()).setParameter("polygon", json.writeValueAsString(obstacle.polygon()))
            .executeUpdate();
      } catch (JsonProcessingException error) {
        throw new IllegalStateException("Obstacle polygon cannot be stored", error);
      }
    }
  }
}
