-- Add soft-delete/archive support
ALTER TABLE incidents
    ADD COLUMN archived_at TIMESTAMP;

-- Add optimistic locking support
-- Existing incidents receive version 0 automatically.
ALTER TABLE incidents
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;