CREATE TABLE organizations
(
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    name VARCHAR(150) NOT NULL,

    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_organizations_status
        CHECK (
            status IN (
                       'ACTIVE',
                       'SUSPENDED',
                       'DELETION_PENDING',
                       'DELETED'
                )
            )
);