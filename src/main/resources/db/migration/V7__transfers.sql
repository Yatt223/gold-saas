CREATE TABLE approval_thresholds (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    currency VARCHAR(3) NOT NULL,
    dual_approval_from NUMERIC(24,6) NOT NULL CHECK (dual_approval_from > 0),
    updated_by UUID NOT NULL REFERENCES users(id),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version BIGINT NOT NULL DEFAULT 0,
    UNIQUE (company_id, currency)
);

CREATE TABLE transfers (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    reference VARCHAR(40) NOT NULL,
    source_type VARCHAR(30) NOT NULL,
    settlement_line_id UUID REFERENCES settlement_lines(id),
    customer_id UUID NOT NULL,
    beneficiary_id UUID NOT NULL,
    origin_branch_id UUID NOT NULL,
    destination_branch_id UUID NOT NULL,
    origin_currency VARCHAR(3) NOT NULL,
    principal_amount NUMERIC(24,6) NOT NULL CHECK (principal_amount > 0),
    fee_percent NUMERIC(7,4),
    fee_mode VARCHAR(20),
    fee_amount NUMERIC(24,6) NOT NULL DEFAULT 0,
    net_amount NUMERIC(24,6) NOT NULL CHECK (net_amount > 0),
    total_collected NUMERIC(24,6) NOT NULL,
    destination_currency VARCHAR(3) NOT NULL,
    fx_rate_id UUID REFERENCES market_rates(id),
    fx_rate NUMERIC(28,10),
    destination_amount NUMERIC(24,6) NOT NULL CHECK (destination_amount > 0),
    status VARCHAR(30) NOT NULL,
    required_approvals INT NOT NULL CHECK (required_approvals IN (1, 2)),
    idempotency_key VARCHAR(100),
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version BIGINT NOT NULL DEFAULT 0,
    UNIQUE (company_id, reference),
    UNIQUE (id, company_id),
    FOREIGN KEY (customer_id, company_id) REFERENCES customers(id, company_id),
    FOREIGN KEY (beneficiary_id, company_id) REFERENCES beneficiaries(id, company_id),
    FOREIGN KEY (origin_branch_id, company_id) REFERENCES branches(id, company_id),
    FOREIGN KEY (destination_branch_id, company_id) REFERENCES branches(id, company_id),
    CHECK (origin_branch_id <> destination_branch_id),
    CHECK ((fx_rate_id IS NULL) = (fx_rate IS NULL)),
    CHECK ((origin_currency = destination_currency) = (fx_rate_id IS NULL))
);
-- une ligne d'achat ne porte qu'un transfert actif à la fois
CREATE UNIQUE INDEX uq_transfers_line_active ON transfers(settlement_line_id)
    WHERE settlement_line_id IS NOT NULL AND status NOT IN ('REJECTED', 'CANCELLED');
CREATE UNIQUE INDEX uq_transfers_idem ON transfers(company_id, created_by, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
CREATE INDEX idx_transfers_origin ON transfers(company_id, origin_branch_id, created_at DESC);

CREATE TABLE transfer_approvals (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    transfer_id UUID NOT NULL,
    approver_id UUID NOT NULL REFERENCES users(id),
    decision VARCHAR(20) NOT NULL,
    reason VARCHAR(500),
    decided_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (transfer_id, approver_id),
    FOREIGN KEY (transfer_id, company_id) REFERENCES transfers(id, company_id)
);

CREATE TABLE transfer_events (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    transfer_id UUID NOT NULL,
    event_type VARCHAR(40) NOT NULL,
    actor_id UUID NOT NULL REFERENCES users(id),
    from_status VARCHAR(30),
    to_status VARCHAR(30),
    reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (transfer_id, company_id) REFERENCES transfers(id, company_id)
);

-- journaux en ajout seul : aucune modification ni suppression, même par erreur applicative
CREATE FUNCTION forbid_change() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Table en ajout seul : % interdit', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER transfer_events_append_only BEFORE UPDATE OR DELETE ON transfer_events
    FOR EACH ROW EXECUTE FUNCTION forbid_change();
CREATE TRIGGER audit_events_append_only BEFORE UPDATE OR DELETE ON audit_events
    FOR EACH ROW EXECUTE FUNCTION forbid_change();