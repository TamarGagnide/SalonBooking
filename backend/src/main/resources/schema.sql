CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE IF NOT EXISTS customers (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL
);

CREATE TABLE IF NOT EXISTS stylists (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL
);

CREATE TABLE IF NOT EXISTS services (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    duration_minutes INT NOT NULL,
    price NUMERIC(10, 2) NOT NULL
);

CREATE TABLE IF NOT EXISTS working_hours (
    id BIGSERIAL PRIMARY KEY,
    stylist_id BIGINT NOT NULL REFERENCES stylists(id),
    day_of_week VARCHAR(10) NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL
);

-- NFR-03: no two ACTIVE appointments for the same stylist may have overlapping
-- [start_time, end_time) ranges, enforced by the database itself (not just app code)
-- so the guarantee holds even under concurrent/simultaneous booking attempts.
CREATE TABLE IF NOT EXISTS appointments (
    id BIGSERIAL PRIMARY KEY,
    customer_id BIGINT NOT NULL REFERENCES customers(id),
    stylist_id BIGINT NOT NULL REFERENCES stylists(id),
    service_id BIGINT NOT NULL REFERENCES services(id),
    start_time TIMESTAMP NOT NULL,
    end_time TIMESTAMP NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT no_overlapping_active_appointments
        EXCLUDE USING gist (
            stylist_id WITH =,
            tsrange(start_time, end_time) WITH &&
        ) WHERE (status = 'ACTIVE')
);

-- Georgian display names (existing databases get the column added on startup)
ALTER TABLE stylists ADD COLUMN IF NOT EXISTS name_ka VARCHAR(255);
ALTER TABLE services ADD COLUMN IF NOT EXISTS name_ka VARCHAR(255);

-- Idempotent booking: a client-generated key makes a retried POST return the original
-- appointment instead of a false 409. Unique per customer, only when a key was sent.
ALTER TABLE appointments ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(64);
CREATE UNIQUE INDEX IF NOT EXISTS uq_appointments_customer_idempotency_key
    ON appointments (customer_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

-- Roles: CUSTOMER (default), STYLIST, ADMIN. Admins are created from ADMIN_EMAIL/ADMIN_PASSWORD at startup.
ALTER TABLE customers ADD COLUMN IF NOT EXISTS role VARCHAR(20) NOT NULL DEFAULT 'CUSTOMER';

-- A stylist can log in: the admin links a customer account to the stylist (SALON-09 schedule access).
ALTER TABLE stylists ADD COLUMN IF NOT EXISTS account_id BIGINT REFERENCES customers(id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_stylists_account ON stylists (account_id) WHERE account_id IS NOT NULL;
