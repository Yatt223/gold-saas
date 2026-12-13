ALTER TABLE transfers
    ADD COLUMN blocked_from VARCHAR(30),
    ADD COLUMN beneficiary_verified_at TIMESTAMPTZ,
    ADD COLUMN beneficiary_verified_by UUID REFERENCES users(id),
    ADD COLUMN failed_verifications INT NOT NULL DEFAULT 0,
    ADD COLUMN completed_at TIMESTAMPTZ;

CREATE INDEX idx_transfers_destination ON transfers(company_id, destination_branch_id, status);

CREATE TABLE transfer_payouts (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    transfer_id UUID NOT NULL,
    amount NUMERIC(24,6) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL,
    proof_document_id UUID NOT NULL REFERENCES documents(id),
    reference VARCHAR(200),
    idempotency_key VARCHAR(100),
    paid_by UUID NOT NULL REFERENCES users(id),
    paid_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (transfer_id, company_id) REFERENCES transfers(id, company_id)
);
CREATE UNIQUE INDEX uq_transfer_payouts_proof ON transfer_payouts(proof_document_id);
CREATE UNIQUE INDEX uq_transfer_payouts_idem ON transfer_payouts(transfer_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE TRIGGER transfer_payouts_append_only BEFORE UPDATE OR DELETE ON transfer_payouts
    FOR EACH ROW EXECUTE FUNCTION forbid_change();