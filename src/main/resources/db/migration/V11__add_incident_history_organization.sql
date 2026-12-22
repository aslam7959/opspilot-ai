-- 1. Add organization_id initially as nullable so existing history records remain valid before backfill
ALTER TABLE incident_history
    ADD COLUMN organization_id BIGINT;

-- 2. Backfill organization_id from each history record's parent incident
UPDATE incident_history ih
SET organization_id = i.organization_id
FROM incidents i
WHERE ih.incident_id = i.id
  AND ih.organization_id IS NULL;

-- 3. Enforce non-null organization ownership on incident history records
ALTER TABLE incident_history
    ALTER COLUMN organization_id SET NOT NULL;

-- 4. Enforce tenant-aware composite foreign key matching the parent incident's organization
ALTER TABLE incident_history
    ADD CONSTRAINT fk_incident_history_incident_organization
        FOREIGN KEY (incident_id, organization_id)
            REFERENCES incidents(id, organization_id);

-- 5. Index organization_id for tenant-scoped history queries
CREATE INDEX idx_incident_history_organization
    ON incident_history (organization_id);

