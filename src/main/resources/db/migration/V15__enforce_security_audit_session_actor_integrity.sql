-- ============================================================
-- V15: Enforce Security Audit Session-Actor Ownership Integrity
-- OpsPilot AI
-- PostgreSQL 18.7
--
-- Replaces the standalone session_id foreign key on
-- security_audit_events with a composite foreign key referencing
-- user_sessions(id, user_id), paired with a CHECK constraint
-- ensuring a non-null session_id always has a non-null
-- actor_user_id.
--
-- Supported combinations:
--   1. session_id IS NULL,     actor_user_id IS NULL     -> VALID (anonymous/global)
--   2. session_id IS NULL,     actor_user_id IS NOT NULL -> VALID (non-session user event)
--   3. session_id IS NOT NULL, actor_user_id IS NULL     -> REJECTED (CHECK)
--   4. session_id IS NOT NULL, actor_user_id IS NOT NULL -> VALID iff (session_id, actor_user_id)
--                                                           exists in user_sessions(id, user_id)
-- ============================================================

ALTER TABLE security_audit_events
    DROP CONSTRAINT fk_security_audit_session,

    ADD CONSTRAINT chk_security_audit_session_requires_actor
        CHECK (
            session_id IS NULL
            OR actor_user_id IS NOT NULL
        ),

    ADD CONSTRAINT fk_security_audit_session_actor
        FOREIGN KEY (session_id, actor_user_id)
            REFERENCES user_sessions(id, user_id);

-- ============================================================
-- END V15
-- ============================================================

