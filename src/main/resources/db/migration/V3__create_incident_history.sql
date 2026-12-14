CREATE TABLE incident_history
(
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    incident_id BIGINT NOT NULL,

    event_type VARCHAR(30) NOT NULL,

    previous_status VARCHAR(30),
    new_status VARCHAR(30),

    previous_assignee_name VARCHAR(100),
    previous_assignee_role VARCHAR(100),

    new_assignee_name VARCHAR(100),
    new_assignee_role VARCHAR(100),

    reason VARCHAR(500),

    actor_name VARCHAR(100) NOT NULL,
    actor_type VARCHAR(20) NOT NULL,

    changed_at TIMESTAMP NOT NULL,

    CONSTRAINT fk_incident_history_incident
        FOREIGN KEY (incident_id)
            REFERENCES incidents(id)
);

-- Optimizes incident timeline queries.
CREATE INDEX idx_incident_history_timeline
    ON incident_history (incident_id, changed_at DESC, id DESC);