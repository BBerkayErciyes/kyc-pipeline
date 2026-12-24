ALTER TABLE kyc_documents DROP CONSTRAINT IF EXISTS kyc_documents_status_check;
ALTER TABLE kyc_documents ADD CONSTRAINT kyc_documents_status_check
    CHECK (status IN ('PENDING', 'PROCESSING', 'VERIFIED', 'REJECTED', 'MANUAL_REVIEW'));

ALTER TABLE kyc_documents ADD COLUMN reviewed_by uuid REFERENCES users (id);
ALTER TABLE kyc_documents ADD COLUMN reviewed_at timestamp(6);
ALTER TABLE kyc_documents ADD COLUMN review_note varchar(500);

CREATE INDEX kyc_documents_open_idx ON kyc_documents (status, created_at)
    WHERE status IN ('PENDING', 'PROCESSING', 'MANUAL_REVIEW');
