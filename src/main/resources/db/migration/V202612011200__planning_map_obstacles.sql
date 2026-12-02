CREATE TABLE map_obstacles (
  id UUID NOT NULL,
  model_version_id UUID NOT NULL REFERENCES map_versions(id) ON DELETE CASCADE,
  floor_id UUID NOT NULL,
  plan_version_id UUID NOT NULL,
  kind VARCHAR(16) NOT NULL CHECK (kind IN ('OBSTACLE', 'WINDOW')),
  polygon JSONB NOT NULL CHECK (
    jsonb_typeof(polygon) = 'object'
    AND polygon ? 'outer' AND jsonb_typeof(polygon->'outer') = 'array'
    AND polygon ? 'holes' AND jsonb_typeof(polygon->'holes') = 'array'
  ),
  PRIMARY KEY (id, model_version_id),
  FOREIGN KEY (plan_version_id, model_version_id, floor_id)
    REFERENCES plan_coordinate_spaces(plan_version_id, model_version_id, floor_id)
);
CREATE INDEX map_obstacles_version_idx ON map_obstacles(model_version_id);
