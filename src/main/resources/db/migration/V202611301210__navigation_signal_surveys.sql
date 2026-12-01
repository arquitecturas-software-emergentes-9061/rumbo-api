CREATE TABLE navigation_signal_surveys (
  id uuid PRIMARY KEY,
  site_id uuid NOT NULL,
  model_version_id uuid NOT NULL,
  floor_id uuid NOT NULL,
  node_id uuid NOT NULL,
  captured_at timestamptz NOT NULL,
  active boolean NOT NULL
);

CREATE INDEX navigation_signal_surveys_site_history
  ON navigation_signal_surveys (site_id, captured_at DESC);
CREATE INDEX navigation_signal_surveys_current
  ON navigation_signal_surveys (site_id, model_version_id) WHERE active;

CREATE TABLE navigation_survey_signals (
  survey_id uuid NOT NULL REFERENCES navigation_signal_surveys (id),
  beacon_id uuid NOT NULL,
  calibration_revision bigint NOT NULL,
  proximity_uuid uuid NOT NULL,
  major integer NOT NULL CHECK (major BETWEEN 0 AND 65535),
  minor integer NOT NULL CHECK (minor BETWEEN 0 AND 65535),
  rssi_dbm double precision NOT NULL CHECK (rssi_dbm >= -127 AND rssi_dbm < 0),
  sample_count integer NOT NULL CHECK (sample_count >= 3),
  dispersion_db double precision NOT NULL CHECK (dispersion_db BETWEEN 0 AND 6),
  PRIMARY KEY (survey_id, beacon_id),
  UNIQUE (survey_id, proximity_uuid, major, minor)
);

CREATE INDEX navigation_survey_signals_beacon ON navigation_survey_signals (beacon_id);
