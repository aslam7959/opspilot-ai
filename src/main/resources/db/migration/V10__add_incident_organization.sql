-- 1. Add organization_id as nullable before backfilling
ALTER TABLE incidents
    ADD COLUMN organization_id BIGINT;

-- 2. Create the development organization only when unlinked incidents exist
INSERT INTO organizations (name, status)
SELECT 'OpsPilot Development', 'ACTIVE'
    WHERE EXISTS (
    SELECT 1
    FROM incidents
    WHERE organization_id IS NULL
)
AND NOT EXISTS (
    SELECT 1
    FROM organizations
    WHERE name = 'OpsPilot Development'
);

-- 3. Backfill existing incidents
UPDATE incidents
SET organization_id = (
    SELECT id
    FROM organizations
    WHERE name = 'OpsPilot Development'
      AND status = 'ACTIVE'
    ORDER BY id ASC
    LIMIT 1
    )
WHERE organization_id IS NULL;

-- 4. Enforce non-null organization ownership
ALTER TABLE incidents
    ALTER COLUMN organization_id SET NOT NULL;

-- 5. Enforce referential integrity
ALTER TABLE incidents
    ADD CONSTRAINT fk_incident_organization
        FOREIGN KEY (organization_id)
            REFERENCES organizations(id);

-- 6. Provide composite key for tenant-aware foreign keys
ALTER TABLE incidents
    ADD CONSTRAINT uk_incident_id_organization
        UNIQUE (id, organization_id);

-- 7. Index organization_id
CREATE INDEX idx_incidents_organization
    ON incidents (organization_id);