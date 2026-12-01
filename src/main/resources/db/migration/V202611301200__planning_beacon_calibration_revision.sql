ALTER TABLE positioning_beacons ADD COLUMN calibration_revision bigint NOT NULL DEFAULT 0;

CREATE FUNCTION advance_beacon_calibration_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF ROW(NEW.floor_id, NEW.x, NEW.y, NEW.active, NEW.proximity_uuid, NEW.major, NEW.minor, NEW.tx_power_dbm)
     IS DISTINCT FROM
     ROW(OLD.floor_id, OLD.x, OLD.y, OLD.active, OLD.proximity_uuid, OLD.major, OLD.minor, OLD.tx_power_dbm) THEN
    NEW.calibration_revision := OLD.calibration_revision + 1;
  END IF;
  RETURN NEW;
END;
$$;

CREATE TRIGGER positioning_beacon_calibration_revision
  BEFORE UPDATE ON positioning_beacons
  FOR EACH ROW EXECUTE FUNCTION advance_beacon_calibration_revision();
