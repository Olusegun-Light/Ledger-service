CREATE TABLE idempotency_keys
(
    idempotency_key VARCHAR(64) PRIMARY KEY,
    request_hash    VARCHAR(64) NOT NULL,
    response        TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
)