-- Events carry a storage key, not an absolute path. Keep only the file name.
ALTER TABLE kyc_documents RENAME COLUMN file_path TO storage_key;
UPDATE kyc_documents SET storage_key = regexp_replace(storage_key, '^.*[/\\]', '');

-- One row per handled event, written in the same transaction as the event's effects.
CREATE TABLE processed_events (
    event_id     uuid         NOT NULL PRIMARY KEY,
    processed_at timestamp(6) NOT NULL
);

CREATE INDEX processed_events_processed_at_idx ON processed_events (processed_at);
