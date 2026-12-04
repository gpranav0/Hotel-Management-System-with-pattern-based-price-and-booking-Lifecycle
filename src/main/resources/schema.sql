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

CREATE TABLE IF NOT EXISTS hotel_tenants (
    id UUID PRIMARY KEY,
    name VARCHAR(100) CHECK (char_length(btrim(name)) > 0),
    join_code VARCHAR(12) NOT NULL UNIQUE
);

INSERT INTO hotel_tenants (id, name, join_code)
VALUES ('00000000-0000-0000-0000-000000000001',
        (SELECT name FROM hotel_workspace WHERE id = 1),
        upper(left(replace(gen_random_uuid()::text, '-', ''), 12)))
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS hotel_tenant_state (
    hotel_id UUID PRIMARY KEY REFERENCES hotel_tenants(id),
    payload BYTEA,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS hotel_accounts (
    email VARCHAR(254) PRIMARY KEY,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(12) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE hotel_accounts
    ADD COLUMN IF NOT EXISTS enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS hotel_id UUID REFERENCES hotel_tenants(id),
    ADD COLUMN IF NOT EXISTS platform_admin BOOLEAN NOT NULL DEFAULT FALSE,
    DROP CONSTRAINT IF EXISTS hotel_accounts_role_check,
    ADD CONSTRAINT hotel_accounts_role_check
        CHECK (role IN ('ADMIN', 'STAFF', 'FRONT_DESK', 'HOUSEKEEPER', 'MANAGER'));

UPDATE hotel_accounts
SET hotel_id = '00000000-0000-0000-0000-000000000001',
    platform_admin = (role = 'ADMIN' AND lower(email) = 'hms@gmail.com')
WHERE hotel_id IS NULL;

ALTER TABLE hotel_accounts ALTER COLUMN hotel_id SET NOT NULL;
CREATE INDEX IF NOT EXISTS hotel_accounts_hotel_id_idx ON hotel_accounts(hotel_id);
