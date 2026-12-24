CREATE TABLE outbox_events (
    id           uuid         NOT NULL PRIMARY KEY,
    aggregate_id uuid         NOT NULL,
    type         varchar(100) NOT NULL,
    payload      text         NOT NULL,
    created_at   timestamp(6) NOT NULL,
    sent_at      timestamp(6),
    attempts     integer      NOT NULL DEFAULT 0
);

CREATE INDEX outbox_events_unsent_idx ON outbox_events (attempts, created_at) WHERE sent_at IS NULL;
CREATE INDEX outbox_events_sent_idx ON outbox_events (sent_at) WHERE sent_at IS NOT NULL;
CREATE INDEX kyc_documents_user_idx ON kyc_documents (user_id);
