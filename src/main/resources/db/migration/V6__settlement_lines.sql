CREATE TABLE settlement_lines (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    purchase_id UUID NOT NULL,
    quote_id UUID NOT NULL REFERENCES gold_quotes(id),
    kind VARCHAR(20) NOT NULL,
    amount NUMERIC(24,6) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL,
    beneficiary_id UUID,
    destination_branch_id UUID,
    status VARCHAR(30) NOT NULL,
    paid_by UUID REFERENCES users(id),
    paid_at TIMESTAMPTZ,
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version BIGINT NOT NULL DEFAULT 0,
    FOREIGN KEY (purchase_id, company_id) REFERENCES gold_purchases(id, company_id),
    FOREIGN KEY (beneficiary_id, company_id) REFERENCES beneficiaries(id, company_id),
    FOREIGN KEY (destination_branch_id, company_id) REFERENCES branches(id, company_id),
    CHECK ((kind = 'TRANSFER' AND beneficiary_id IS NOT NULL AND destination_branch_id IS NOT NULL)
        OR (kind = 'CASH' AND beneficiary_id IS NULL AND destination_branch_id IS NULL)),
    CHECK ((status = 'PAID') = (paid_at IS NOT NULL AND paid_by IS NOT NULL))
);
CREATE INDEX idx_settlement_lines_purchase ON settlement_lines(company_id, purchase_id);