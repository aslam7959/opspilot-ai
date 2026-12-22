CREATE TABLE organization_memberships
(
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    user_id BIGINT NOT NULL,

    organization_id BIGINT NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'INVITED',

    joined_at TIMESTAMP,

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_membership_user
        FOREIGN KEY (user_id)
            REFERENCES users(id),

    CONSTRAINT fk_membership_organization
        FOREIGN KEY (organization_id)
            REFERENCES organizations(id),

    CONSTRAINT uk_membership_user_organization
        UNIQUE (user_id, organization_id),

    CONSTRAINT chk_membership_status
        CHECK (
            status IN (
                       'INVITED',
                       'ACTIVE',
                       'SUSPENDED',
                       'INACTIVE'
                )
            ),

            CONSTRAINT uk_membership_id_organization
            UNIQUE (id, organization_id)
);

CREATE INDEX idx_memberships_organization_status
    ON organization_memberships (organization_id, status);

CREATE INDEX idx_memberships_user_status
    ON organization_memberships (user_id, status);