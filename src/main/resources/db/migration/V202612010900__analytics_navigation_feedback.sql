-- Analytics (TS-31): ratings and incident reports as the visitors sent them, with their comment. Like the rest of the
-- telemetry they have no visitor. The dashboard reads analytics_feedback_facts, filled from their events.

CREATE TABLE analytics_navigation_ratings (
    id                         uuid         PRIMARY KEY,
    navigation_session_id      uuid         NOT NULL,
    site_id                    uuid         NOT NULL,
    destination_node_reference varchar(100),
    score                      smallint     NOT NULL,
    comment                    varchar(500),
    rated_at                   timestamptz  NOT NULL,
    -- A session is rated once.
    CONSTRAINT ux_analytics_navigation_ratings_session UNIQUE (navigation_session_id),
    CONSTRAINT ck_analytics_navigation_ratings_score CHECK (score BETWEEN 1 AND 5)
);

CREATE TABLE analytics_incident_reports (
    id                    uuid             PRIMARY KEY,
    navigation_session_id uuid,
    site_id               uuid             NOT NULL,
    floor_id              uuid,
    node_reference        varchar(100),
    category              varchar(30)      NOT NULL,
    position_x            double precision,
    position_y            double precision,
    comment               varchar(500),
    reported_at           timestamptz      NOT NULL,
    CONSTRAINT ck_analytics_incident_reports_category CHECK (category IN ('BLOCKED_PATH', 'WRONG_DIRECTIONS',
        'MAP_MISMATCH', 'SIGNAL_LOST', 'ACCESSIBILITY_BARRIER', 'OTHER')),
    CONSTRAINT ck_analytics_incident_reports_location CHECK ((position_x IS NULL) = (position_y IS NULL)
        AND (floor_id IS NOT NULL OR (position_x IS NULL AND node_reference IS NULL)))
);
