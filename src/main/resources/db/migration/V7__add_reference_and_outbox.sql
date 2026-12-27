ALTER TABLE journal_entries ADD COLUMN reference VARCHAR(100);

CREATE TABLE ledger_outbox
(
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entry_id     VARCHAR(64) NOT NULL REFERENCES journal_entries (id),
    event_type   VARCHAR(64) NOT NULL,
    payload      TEXT        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ
);

CREATE INDEX ledger_outbox_unpublished_idx ON ledger_outbox (id) WHERE published_at IS NULL;
