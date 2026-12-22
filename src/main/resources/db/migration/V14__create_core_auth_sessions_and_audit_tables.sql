-- ============================================================
-- V14: Core Authentication Sessions, Refresh Tokens,
--      Security Audit Events & Login Attempt Monitoring
-- OpsPilot AI
-- PostgreSQL 18.7
--
-- IMPORTANT IMPLEMENTATION & OPERATIONAL CONTRACTS:
-- 1. All TIMESTAMPTZ columns must map to java.time.Instant
--    (or OffsetDateTime) in Java/JPA.
-- 2. No ON DELETE CASCADE is used on any foreign key so
--    historical security records are preserved.
-- 3. Failed-login telemetry (login_attempts) and security
--    audit records (security_audit_events) MUST commit in an
--    independent transaction (e.g., Propagation.REQUIRES_NEW)
--    so authentication or business rollbacks never erase
--    security telemetry.
-- 4. login_attempts.identifier_hash MUST store the 64-char
--    lowercase hex HMAC-SHA256 digest of the normalized
--    identifier (LOWER(BTRIM(identifier))) computed with a
--    dedicated application HMAC secret (never ordinary
--    SHA-256 and never the raw password).
--    Key rotation: keep the dedicated HMAC secret externalized
--    and versioned (identifier_hash_key_version). During
--    rotation, write with the new key version and query active
--    sliding windows using both current and previous HMAC
--    digests until the maximum rate-limit window elapses.
-- ============================================================


-- ------------------------------------------------------------
-- 1. User sessions
-- Authoritative server-side session state governing active
-- organization context, idle timeout, absolute lifetime,
-- MFA verification state, and immediate revocation.
-- ------------------------------------------------------------

CREATE TABLE user_sessions (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    public_id UUID NOT NULL DEFAULT gen_random_uuid(),

    user_id BIGINT NOT NULL,

    -- Nullable to allow multi-organization users to authenticate
    -- before selecting or switching an active organization.
    organization_id BIGINT,

    auth_method VARCHAR(20) NOT NULL,

    mfa_verified BOOLEAN NOT NULL DEFAULT FALSE,

    mfa_verified_at TIMESTAMPTZ,

    ip_address VARCHAR(45),

    user_agent VARCHAR(512),

    last_activity_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    idle_expires_at TIMESTAMPTZ NOT NULL,

    absolute_expires_at TIMESTAMPTZ NOT NULL,

    revoked_at TIMESTAMPTZ,

    revocation_reason VARCHAR(50),

    version BIGINT NOT NULL DEFAULT 0,

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uk_user_sessions_public_id
        UNIQUE (public_id),

    CONSTRAINT uk_user_sessions_id_user
        UNIQUE (id, user_id),

    CONSTRAINT fk_user_sessions_user
        FOREIGN KEY (user_id)
            REFERENCES users(id),

    CONSTRAINT fk_user_sessions_organization
        FOREIGN KEY (organization_id)
            REFERENCES organizations(id),

    -- MATCH SIMPLE: ignored when organization_id IS NULL;
    -- when organization_id IS NOT NULL, guarantees a matching
    -- membership row exists for (user_id, organization_id).
    CONSTRAINT fk_user_sessions_membership
        FOREIGN KEY (user_id, organization_id)
            REFERENCES organization_memberships(user_id, organization_id),

    CONSTRAINT chk_user_sessions_auth_method
        CHECK (
            auth_method IN (
                'LOCAL',
                'OIDC',
                'SAML',
                'BREAK_GLASS'
            )
        ),

    CONSTRAINT chk_user_sessions_mfa_consistency
        CHECK (
            (mfa_verified = FALSE AND mfa_verified_at IS NULL)
            OR (mfa_verified = TRUE AND mfa_verified_at IS NOT NULL)
        ),

    CONSTRAINT chk_user_sessions_last_activity
        CHECK (last_activity_at >= created_at),

    CONSTRAINT chk_user_sessions_absolute_expiry
        CHECK (absolute_expires_at > created_at),

    CONSTRAINT chk_user_sessions_idle_expiry
        CHECK (
            idle_expires_at > created_at
            AND idle_expires_at <= absolute_expires_at
        ),

    CONSTRAINT chk_user_sessions_revoked_at
        CHECK (
            revoked_at IS NULL
            OR revoked_at >= created_at
        ),

    CONSTRAINT chk_user_sessions_revocation_reason
        CHECK (
            (revoked_at IS NULL AND revocation_reason IS NULL)
            OR (
                revoked_at IS NOT NULL
                AND revocation_reason IS NOT NULL
                AND BTRIM(revocation_reason) <> ''
            )
        ),

    CONSTRAINT chk_user_sessions_version
        CHECK (version >= 0)
);

CREATE INDEX idx_user_sessions_user_active
    ON user_sessions (user_id, created_at DESC)
    WHERE revoked_at IS NULL;

CREATE INDEX idx_user_sessions_org_active
    ON user_sessions (organization_id, user_id)
    WHERE revoked_at IS NULL
      AND organization_id IS NOT NULL;

CREATE INDEX idx_user_sessions_expiry
    ON user_sessions (absolute_expires_at)
    WHERE revoked_at IS NULL;


-- ------------------------------------------------------------
-- 2. Refresh tokens
-- Store 64-character lowercase hex SHA-256 token hashes only,
-- never raw refresh tokens.
--
-- IMPORTANT SERVICE CONTRACTS:
-- - Refresh-token expiration MUST be bounded within the parent
--   session's absolute_expires_at (and idle policy).
-- - Rotation MUST lock the active token/session row, mark the
--   current token used_at, flush, insert the replacement token,
--   and link replaced_by_token_id inside one transaction.
-- - Presenting an already-used token MUST trigger replay/theft
--   detection revoking the parent session and all unused,
--   unrevoked tokens in the token family.
-- ------------------------------------------------------------

CREATE TABLE refresh_tokens (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    session_id BIGINT NOT NULL,

    user_id BIGINT NOT NULL,

    token_hash VARCHAR(64) NOT NULL,

    token_family_id UUID NOT NULL,

    replaced_by_token_id BIGINT,

    expires_at TIMESTAMPTZ NOT NULL,

    used_at TIMESTAMPTZ,

    revoked_at TIMESTAMPTZ,

    revocation_reason VARCHAR(50),

    issued_ip_address VARCHAR(45),

    issued_user_agent VARCHAR(512),

    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uk_refresh_tokens_token_hash
        UNIQUE (token_hash),

    CONSTRAINT uk_refresh_tokens_lineage_identity
        UNIQUE (id, session_id, user_id, token_family_id),

    -- Guarantees refresh_tokens.user_id always matches
    -- the owning user of user_sessions(session_id).
    CONSTRAINT fk_refresh_tokens_session_user
        FOREIGN KEY (session_id, user_id)
            REFERENCES user_sessions(id, user_id),

    -- Guarantees replaced_by_token_id references a token
    -- belonging to the same session, user, and token family.
    CONSTRAINT fk_refresh_tokens_replaced_by_lineage
        FOREIGN KEY (replaced_by_token_id, session_id, user_id, token_family_id)
            REFERENCES refresh_tokens(id, session_id, user_id, token_family_id),

    CONSTRAINT chk_refresh_tokens_token_hash
        CHECK (token_hash ~ '^[0-9a-f]{64}$'),

    CONSTRAINT chk_refresh_tokens_expiry
        CHECK (expires_at > created_at),

    CONSTRAINT chk_refresh_tokens_used_at
        CHECK (
            used_at IS NULL
            OR used_at >= created_at
        ),

    CONSTRAINT chk_refresh_tokens_revoked_at
        CHECK (
            revoked_at IS NULL
            OR revoked_at >= created_at
        ),

    CONSTRAINT chk_refresh_tokens_state
        CHECK (
            NOT (
                used_at IS NOT NULL
                AND revoked_at IS NOT NULL
            )
        ),

    CONSTRAINT chk_refresh_tokens_not_self_replaced
        CHECK (
            replaced_by_token_id IS NULL
            OR replaced_by_token_id <> id
        ),

    CONSTRAINT chk_refresh_tokens_replacement_requires_used
        CHECK (
            replaced_by_token_id IS NULL
            OR used_at IS NOT NULL
        ),

    CONSTRAINT chk_refresh_tokens_revocation_reason
        CHECK (
            (revoked_at IS NULL AND revocation_reason IS NULL)
            OR (
                revoked_at IS NOT NULL
                AND revocation_reason IS NOT NULL
                AND BTRIM(revocation_reason) <> ''
            )
        )
);

-- At most one active (unused, unrevoked) refresh token per rotation family.
CREATE UNIQUE INDEX uk_refresh_tokens_active_family
    ON refresh_tokens (token_family_id)
    WHERE used_at IS NULL
      AND revoked_at IS NULL;

-- Enforces a strict linear rotation chain (no two tokens may point
-- to the same replacement token).
CREATE UNIQUE INDEX uk_refresh_tokens_replaced_by
    ON refresh_tokens (replaced_by_token_id)
    WHERE replaced_by_token_id IS NOT NULL;

CREATE INDEX idx_refresh_tokens_session_active
    ON refresh_tokens (session_id)
    WHERE used_at IS NULL
      AND revoked_at IS NULL;

CREATE INDEX idx_refresh_tokens_user_active
    ON refresh_tokens (user_id)
    WHERE used_at IS NULL
      AND revoked_at IS NULL;

CREATE INDEX idx_refresh_tokens_expiry
    ON refresh_tokens (expires_at)
    WHERE used_at IS NULL
      AND revoked_at IS NULL;


-- ------------------------------------------------------------
-- 3. Security audit events
-- Append-only, tamper-evident forensic log for global and
-- organization-scoped security events.
-- Never store passwords, password hashes, raw tokens, MFA
-- secrets, or session cookies in details.
-- ------------------------------------------------------------

CREATE TABLE security_audit_events (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    event_type VARCHAR(60) NOT NULL,

    outcome VARCHAR(20) NOT NULL,

    severity VARCHAR(20) NOT NULL DEFAULT 'INFO',

    -- Nullable for global or pre-tenant security events.
    organization_id BIGINT,

    -- Nullable for unauthenticated, anonymous, or system events.
    actor_user_id BIGINT,

    actor_type VARCHAR(20) NOT NULL,

    session_id BIGINT,

    target_type VARCHAR(50),

    target_id VARCHAR(100),

    correlation_id VARCHAR(100),

    ip_address VARCHAR(45),

    user_agent VARCHAR(512),

    details JSONB,

    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_security_audit_organization
        FOREIGN KEY (organization_id)
            REFERENCES organizations(id),

    CONSTRAINT fk_security_audit_actor_user
        FOREIGN KEY (actor_user_id)
            REFERENCES users(id),

    CONSTRAINT fk_security_audit_session
        FOREIGN KEY (session_id)
            REFERENCES user_sessions(id),

    CONSTRAINT chk_security_audit_event_type
        CHECK (event_type ~ '^[A-Z][A-Z0-9_]{1,59}$'),

    CONSTRAINT chk_security_audit_outcome
        CHECK (
            outcome IN (
                'SUCCESS',
                'FAILURE',
                'DENIED'
            )
        ),

    CONSTRAINT chk_security_audit_severity
        CHECK (
            severity IN (
                'INFO',
                'WARN',
                'HIGH',
                'CRITICAL'
            )
        ),

    CONSTRAINT chk_security_audit_actor_type
        CHECK (
            actor_type IN (
                'HUMAN',
                'SYSTEM',
                'AI_AGENT',
                'ANONYMOUS'
            )
        ),

    CONSTRAINT chk_security_audit_anonymous_actor
        CHECK (
            actor_type <> 'ANONYMOUS'
            OR actor_user_id IS NULL
        ),

    CONSTRAINT chk_security_audit_target_pair
        CHECK (
            (target_type IS NULL AND target_id IS NULL)
            OR (
                target_type IS NOT NULL
                AND BTRIM(target_type) <> ''
                AND target_id IS NOT NULL
                AND BTRIM(target_id) <> ''
            )
        )
);

CREATE INDEX idx_security_audit_org_occurred
    ON security_audit_events (organization_id, occurred_at DESC, id DESC)
    WHERE organization_id IS NOT NULL;

CREATE INDEX idx_security_audit_actor_occurred
    ON security_audit_events (actor_user_id, occurred_at DESC, id DESC)
    WHERE actor_user_id IS NOT NULL;

CREATE INDEX idx_security_audit_type_occurred
    ON security_audit_events (event_type, occurred_at DESC);

CREATE INDEX idx_security_audit_occurred
    ON security_audit_events (occurred_at DESC, id DESC);

-- Enforce append-only immutability at the PostgreSQL database level.
CREATE OR REPLACE FUNCTION prevent_security_audit_event_mutation()
    RETURNS TRIGGER
    LANGUAGE plpgsql
    SET search_path = ''
AS $$
BEGIN
    RAISE EXCEPTION 'security_audit_events is append-only; % is not permitted', TG_OP
        USING ERRCODE = '42501';
END;
$$;

CREATE TRIGGER trg_security_audit_events_immutable
    BEFORE UPDATE OR DELETE OR TRUNCATE
    ON security_audit_events
    FOR EACH STATEMENT
    EXECUTE FUNCTION prevent_security_audit_event_mutation();


-- ------------------------------------------------------------
-- 4. Login attempts
-- Operational login-attempt telemetry for brute-force
-- monitoring, sliding-window throttling, and anomaly analysis.
--
-- identifier_hash MUST be computed with HMAC-SHA256 using a
-- dedicated, externalized application secret (not plain
-- SHA-256), storing only the 64-character lowercase hex digest.
-- ------------------------------------------------------------

CREATE TABLE login_attempts (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    identifier_hash VARCHAR(64) NOT NULL,

    identifier_hash_key_version SMALLINT NOT NULL DEFAULT 1,

    user_id BIGINT,

    organization_id BIGINT,

    auth_method VARCHAR(20) NOT NULL DEFAULT 'LOCAL',

    outcome VARCHAR(20) NOT NULL,

    failure_reason VARCHAR(50),

    ip_address VARCHAR(45),

    user_agent VARCHAR(512),

    attempted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_login_attempts_user
        FOREIGN KEY (user_id)
            REFERENCES users(id),

    CONSTRAINT fk_login_attempts_organization
        FOREIGN KEY (organization_id)
            REFERENCES organizations(id),

    CONSTRAINT chk_login_attempts_identifier_hash
        CHECK (identifier_hash ~ '^[0-9a-f]{64}$'),

    CONSTRAINT chk_login_attempts_identifier_hash_key_version
        CHECK (identifier_hash_key_version >= 1),

    CONSTRAINT chk_login_attempts_auth_method
        CHECK (
            auth_method IN (
                'LOCAL',
                'OIDC',
                'SAML',
                'BREAK_GLASS'
            )
        ),

    CONSTRAINT chk_login_attempts_outcome
        CHECK (
            outcome IN (
                'SUCCESS',
                'FAILURE',
                'LOCKED',
                'BLOCKED'
            )
        ),

    CONSTRAINT chk_login_attempts_failure_reason
        CHECK (
            (outcome = 'SUCCESS' AND failure_reason IS NULL)
            OR (
                outcome <> 'SUCCESS'
                AND failure_reason IS NOT NULL
                AND BTRIM(failure_reason) <> ''
            )
        )
);

CREATE INDEX idx_login_attempts_identifier_time
    ON login_attempts (identifier_hash, attempted_at DESC);

CREATE INDEX idx_login_attempts_ip_time
    ON login_attempts (ip_address, attempted_at DESC)
    WHERE ip_address IS NOT NULL;

CREATE INDEX idx_login_attempts_user_time
    ON login_attempts (user_id, attempted_at DESC)
    WHERE user_id IS NOT NULL;

CREATE INDEX idx_login_attempts_attempted_at
    ON login_attempts (attempted_at DESC);


-- ============================================================
-- END V14
-- ============================================================

