-- 1. Add lifecycle milestone timestamps and resolution metadata to incidents
ALTER TABLE incidents
    ADD COLUMN acknowledged_at TIMESTAMP,
    ADD COLUMN resolved_at TIMESTAMP,
    ADD COLUMN closed_at TIMESTAMP,
    ADD COLUMN root_cause_summary TEXT,
    ADD COLUMN resolution_summary TEXT;

-- 2. Create incident_comments table with tenant-aware composite FK to incidents(id, organization_id)
CREATE TABLE incident_comments
(
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    version BIGINT NOT NULL DEFAULT 0,

    incident_id BIGINT NOT NULL,

    organization_id BIGINT NOT NULL,

    comment_type VARCHAR(30) NOT NULL DEFAULT 'INVESTIGATION',

    body TEXT NOT NULL,

    author_name VARCHAR(100) NOT NULL,

    author_type VARCHAR(20) NOT NULL,

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_incident_comment_incident_organization
        FOREIGN KEY (incident_id, organization_id)
            REFERENCES incidents(id, organization_id),

    CONSTRAINT chk_incident_comment_type
        CHECK (comment_type IN ('INVESTIGATION', 'STATUS_UPDATE', 'RESOLUTION', 'AI_NOTE')),

    CONSTRAINT chk_incident_comment_author_type
        CHECK (author_type IN ('HUMAN', 'SYSTEM', 'AI_AGENT'))
);

-- 3. Optimize chronological comment timelines and organization-scoped queries
CREATE INDEX idx_incident_comments_incident_timeline
    ON incident_comments (incident_id, created_at ASC, id ASC);

CREATE INDEX idx_incident_comments_organization
    ON incident_comments (organization_id);

