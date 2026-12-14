CREATE TABLE incidents
(
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    title VARCHAR(255) NOT NULL,
    description TEXT NOT NULL,

    severity VARCHAR(10) NOT NULL,
    status VARCHAR(30) NOT NULL,

    assignee_name VARCHAR(100) NOT NULL,
    assignee_role VARCHAR(100) NOT NULL,

    created_at TIMESTAMP,
    updated_at TIMESTAMP
);