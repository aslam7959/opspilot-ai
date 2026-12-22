CREATE TABLE membership_roles
(
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    membership_id BIGINT NOT NULL,

    organization_id BIGINT NOT NULL,

    role_id BIGINT NOT NULL,

    valid_from TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    expires_at TIMESTAMP,

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    revoked_at TIMESTAMP,

    CONSTRAINT fk_membership_role_membership
        FOREIGN KEY (membership_id, organization_id)
            REFERENCES organization_memberships(id, organization_id),

    CONSTRAINT fk_membership_role_role
        FOREIGN KEY (role_id, organization_id)
            REFERENCES roles(id, organization_id),

    CONSTRAINT chk_membership_role_expiry
        CHECK (expires_at IS NULL OR expires_at > valid_from),

    CONSTRAINT chk_membership_role_revocation
        CHECK (revoked_at IS NULL OR revoked_at >= valid_from)
);

CREATE INDEX idx_membership_roles_organization_membership
    ON membership_roles (organization_id, membership_id);

CREATE INDEX idx_membership_roles_role
    ON membership_roles (role_id);

CREATE INDEX idx_membership_roles_expiry
    ON membership_roles (membership_id, expires_at);

CREATE UNIQUE INDEX uk_active_permanent_membership_role
    ON membership_roles (membership_id, role_id)
    WHERE revoked_at IS NULL AND expires_at IS NULL;