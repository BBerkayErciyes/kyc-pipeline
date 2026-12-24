-- Store instants instead of local times without a zone. Existing values are read in the
-- session time zone, which the driver sets to the zone of the application that wrote them.
ALTER TABLE users
    ALTER COLUMN created_at TYPE timestamptz(6);
ALTER TABLE kyc_documents
    ALTER COLUMN created_at TYPE timestamptz(6),
    ALTER COLUMN updated_at TYPE timestamptz(6),
    ALTER COLUMN reviewed_at TYPE timestamptz(6);
ALTER TABLE outbox_events
    ALTER COLUMN created_at TYPE timestamptz(6),
    ALTER COLUMN sent_at TYPE timestamptz(6);
ALTER TABLE processed_events
    ALTER COLUMN processed_at TYPE timestamptz(6);
