CREATE TABLE IF NOT EXISTS hotel_state (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    payload BYTEA,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO hotel_state (id) VALUES (1) ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS hotel_workspace (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    name VARCHAR(100) NOT NULL CHECK (char_length(btrim(name)) > 0)
);

CREATE TABLE IF NOT EXISTS hotel_accounts (
    email VARCHAR(254) PRIMARY KEY,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(12) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE hotel_accounts
    ADD COLUMN IF NOT EXISTS enabled BOOLEAN NOT NULL DEFAULT TRUE,
    DROP CONSTRAINT IF EXISTS hotel_accounts_role_check,
    ADD CONSTRAINT hotel_accounts_role_check
        CHECK (role IN ('ADMIN', 'STAFF', 'FRONT_DESK', 'HOUSEKEEPER', 'MANAGER'));
