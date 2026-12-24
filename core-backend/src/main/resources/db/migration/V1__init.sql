-- Matches the schema Hibernate generated before Flyway was introduced,
-- so an existing database can be baselined at version 1.
CREATE TABLE users (
    id            uuid         NOT NULL PRIMARY KEY,
    email         varchar(255) NOT NULL UNIQUE,
    password_hash varchar(255) NOT NULL,
    role          varchar(255) NOT NULL CHECK (role IN ('USER', 'ADMIN')),
    created_at    timestamp(6) NOT NULL
);

CREATE TABLE kyc_documents (
    id               uuid         NOT NULL PRIMARY KEY,
    user_id          uuid         NOT NULL REFERENCES users (id),
    file_path        varchar(255) NOT NULL,
    status           varchar(255) NOT NULL
        CONSTRAINT kyc_documents_status_check CHECK (status IN ('PENDING', 'VERIFIED', 'REJECTED')),
    extracted_data   jsonb,
    rejection_reason varchar(255),
    created_at       timestamp(6) NOT NULL,
    updated_at       timestamp(6)
);
