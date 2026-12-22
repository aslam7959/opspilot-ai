CREATE TABLE user_identities
(
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    user_id BIGINT NOT NULL,

    provider VARCHAR(20) NOT NULL,

    issuer VARCHAR(500) NOT NULL,

    subject VARCHAR(255) NOT NULL,

    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_user_identity_user
        FOREIGN KEY (user_id)
            REFERENCES users(id),

    CONSTRAINT uk_user_identity_provider_issuer_subject
        UNIQUE (provider, issuer, subject),

    CONSTRAINT chk_user_identity_provider
        CHECK (provider IN ('LOCAL', 'OIDC', 'SAML'))
);

CREATE INDEX idx_user_identity_user
    ON user_identities (user_id);

