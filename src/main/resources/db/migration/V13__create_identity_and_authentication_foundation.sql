-- ============================================================
-- V13: Identity, Local Credentials & Authentication Policies
-- OpsPilot AI
-- PostgreSQL 18.7
--
-- IMPORTANT:
-- All TIMESTAMPTZ columns must map to java.time.Instant
-- (or OffsetDateTime) in Java/JPA.
-- ============================================================


-- ------------------------------------------------------------
-- 1. Enhance users with a canonical normalized email address
-- ------------------------------------------------------------

ALTER TABLE users
    ADD COLUMN email VARCHAR(254) NOT NULL,
    ADD COLUMN email_verified_at TIMESTAMPTZ;

ALTER TABLE users
    ADD CONSTRAINT uk_users_email
        UNIQUE (email);

ALTER TABLE users
    ADD CONSTRAINT chk_users_email_normalized
        CHECK (
            email = LOWER(BTRIM(email))
                AND POSITION('@' IN email) > 1
                AND POSITION('@' IN email) < LENGTH(email)
                AND email !~ '\s'
    );


-- ------------------------------------------------------------
-- 2. Local credentials
-- One credential per user.
-- SSO-only users do not require local credentials.
-- ------------------------------------------------------------

CREATE TABLE local_credentials (
                                   user_id BIGINT PRIMARY KEY,

                                   password_hash VARCHAR(255) NOT NULL,

                                   password_updated_at TIMESTAMPTZ NOT NULL
                                                           DEFAULT CURRENT_TIMESTAMP,

                                   must_change_password BOOLEAN NOT NULL
                                                           DEFAULT FALSE,

                                   failed_login_attempts INTEGER NOT NULL
                                                           DEFAULT 0,

                                   locked_until TIMESTAMPTZ,

                                   version BIGINT NOT NULL DEFAULT 0,

                                   created_at TIMESTAMPTZ NOT NULL
                                                           DEFAULT CURRENT_TIMESTAMP,

                                   updated_at TIMESTAMPTZ NOT NULL
                                                           DEFAULT CURRENT_TIMESTAMP,

                                   CONSTRAINT fk_local_credentials_user
                                       FOREIGN KEY (user_id)
                                           REFERENCES users(id),

                                   CONSTRAINT chk_local_credentials_password_hash_not_blank
                                       CHECK (BTRIM(password_hash) <> ''),

                                   CONSTRAINT chk_local_credentials_failed_attempts
                                       CHECK (failed_login_attempts >= 0),

                                   CONSTRAINT chk_local_credentials_version
                                       CHECK (version >= 0)
);


-- ------------------------------------------------------------
-- 3. Password reset tokens
-- Store SHA-256 token hashes, never raw tokens.
-- ------------------------------------------------------------

CREATE TABLE password_reset_tokens (
                                       id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

                                       user_id BIGINT NOT NULL,

                                       token_hash VARCHAR(64) NOT NULL,

                                       expires_at TIMESTAMPTZ NOT NULL,

                                       used_at TIMESTAMPTZ,

                                       revoked_at TIMESTAMPTZ,

                                       created_at TIMESTAMPTZ NOT NULL
                                           DEFAULT CURRENT_TIMESTAMP,

                                       CONSTRAINT fk_password_reset_tokens_user
                                           FOREIGN KEY (user_id)
                                               REFERENCES users(id),

                                       CONSTRAINT uk_password_reset_token_hash
                                           UNIQUE (token_hash),

                                       CONSTRAINT chk_password_reset_token_hash
                                           CHECK (token_hash ~ '^[0-9a-f]{64}$'),

    CONSTRAINT chk_password_reset_expiry
        CHECK (expires_at > created_at),

    CONSTRAINT chk_password_reset_used_at
        CHECK (
            used_at IS NULL
            OR used_at >= created_at
        ),

    CONSTRAINT chk_password_reset_revoked_at
        CHECK (
            revoked_at IS NULL
            OR revoked_at >= created_at
        ),

    CONSTRAINT chk_password_reset_state
        CHECK (
            NOT (
                used_at IS NOT NULL
                AND revoked_at IS NOT NULL
            )
        )
);


-- At most one unconsumed/unrevoked reset token per user.
--
-- IMPORTANT:
-- The service must lock the user/credential row and revoke
-- all previous unconsumed tokens, including expired tokens,
-- before inserting a replacement token.

CREATE UNIQUE INDEX uk_password_reset_active_user
    ON password_reset_tokens (user_id)
    WHERE used_at IS NULL
      AND revoked_at IS NULL;


CREATE INDEX idx_password_reset_expiry
    ON password_reset_tokens (expires_at)
    WHERE used_at IS NULL
      AND revoked_at IS NULL;


-- ------------------------------------------------------------
-- 4. Organization authentication policies
-- One policy per organization.
-- ------------------------------------------------------------

CREATE TABLE organization_auth_policies (
                                            organization_id BIGINT PRIMARY KEY,

                                            auth_mode VARCHAR(30) NOT NULL
                                                                    DEFAULT 'LOCAL_AND_SSO',

                                            mfa_policy VARCHAR(30) NOT NULL
                                                                    DEFAULT 'OPTIONAL',

                                            password_min_length INTEGER NOT NULL
                                                                    DEFAULT 12,

                                            access_token_ttl_minutes INTEGER NOT NULL
                                                                    DEFAULT 15,

                                            session_idle_timeout_minutes INTEGER NOT NULL
                                                                    DEFAULT 60,

                                            session_max_lifetime_hours INTEGER NOT NULL
                                                                    DEFAULT 24,

                                            allow_trusted_devices BOOLEAN NOT NULL
                                                                    DEFAULT TRUE,

                                            trusted_device_ttl_days INTEGER NOT NULL
                                                                    DEFAULT 30,

                                            version BIGINT NOT NULL DEFAULT 0,

                                            created_at TIMESTAMPTZ NOT NULL
                                                                    DEFAULT CURRENT_TIMESTAMP,

                                            updated_at TIMESTAMPTZ NOT NULL
                                                                    DEFAULT CURRENT_TIMESTAMP,

                                            CONSTRAINT fk_org_auth_policies_organization
                                                FOREIGN KEY (organization_id)
                                                    REFERENCES organizations(id),

                                            CONSTRAINT chk_org_auth_mode
                                                CHECK (
                                                    auth_mode IN (
                                                                  'LOCAL_ONLY',
                                                                  'LOCAL_AND_SSO',
                                                                  'SSO_ONLY'
                                                        )
                                                    ),

                                            CONSTRAINT chk_org_mfa_policy
                                                CHECK (
                                                    mfa_policy IN (
                                                                   'OPTIONAL',
                                                                   'REQUIRED_FOR_ADMINS',
                                                                   'REQUIRED_FOR_ALL'
                                                        )
                                                    ),

                                            CONSTRAINT chk_org_password_min_length
                                                CHECK (
                                                    password_min_length BETWEEN 12 AND 128
                                                    ),

                                            CONSTRAINT chk_org_access_token_ttl
                                                CHECK (
                                                    access_token_ttl_minutes BETWEEN 5 AND 60
                                                    ),

                                            CONSTRAINT chk_org_session_idle_timeout
                                                CHECK (
                                                    session_idle_timeout_minutes BETWEEN 5 AND 1440
                                                    ),

                                            CONSTRAINT chk_org_session_max_lifetime
                                                CHECK (
                                                    session_max_lifetime_hours BETWEEN 1 AND 720
                                                    ),

                                            CONSTRAINT chk_org_session_timeout_order
                                                CHECK (
                                                    access_token_ttl_minutes
                                                        <= session_idle_timeout_minutes
                                                        AND session_idle_timeout_minutes
                                                        <= session_max_lifetime_hours * 60
                                                    ),

                                            CONSTRAINT chk_org_trusted_device_ttl
                                                CHECK (
                                                    trusted_device_ttl_days BETWEEN 1 AND 365
                                                    ),

                                            CONSTRAINT chk_org_auth_policy_version
                                                CHECK (version >= 0)
);


-- ------------------------------------------------------------
-- 5. Backfill default authentication policies
-- for all existing organizations.
-- ------------------------------------------------------------

INSERT INTO organization_auth_policies (
    organization_id,
    auth_mode,
    mfa_policy,
    password_min_length,
    access_token_ttl_minutes,
    session_idle_timeout_minutes,
    session_max_lifetime_hours,
    allow_trusted_devices,
    trusted_device_ttl_days
)
SELECT
    id,
    'LOCAL_AND_SSO',
    'OPTIONAL',
    12,
    15,
    60,
    24,
    TRUE,
    30
FROM organizations
    ON CONFLICT (organization_id) DO NOTHING;


-- ============================================================
-- END V13
-- ============================================================