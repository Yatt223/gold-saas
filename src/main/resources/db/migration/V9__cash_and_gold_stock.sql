CREATE TABLE cash_entries (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    branch_id UUID NOT NULL,
    currency VARCHAR(3) NOT NULL,
    direction VARCHAR(3) NOT NULL CHECK (direction IN ('IN', 'OUT')),
    amount NUMERIC(24,6) NOT NULL CHECK (amount > 0),
    entry_type VARCHAR(30) NOT NULL,
    source_type VARCHAR(30),
    source_id UUID,
    reversal_of UUID REFERENCES cash_entries(id),
    reason VARCHAR(500),
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (branch_id, company_id) REFERENCES branches(id, company_id)
);
CREATE INDEX idx_cash_entries_balance ON cash_entries(company_id, branch_id, currency);
-- un événement métier n'écrit qu'une fois dans la caisse
CREATE UNIQUE INDEX uq_cash_entries_source ON cash_entries(source_type, source_id, entry_type)
    WHERE source_id IS NOT NULL;
-- une écriture n'est contrepassée qu'une seule fois
CREATE UNIQUE INDEX uq_cash_entries_reversal ON cash_entries(reversal_of) WHERE reversal_of IS NOT NULL;

CREATE TABLE cash_counts (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    branch_id UUID NOT NULL,
    currency VARCHAR(3) NOT NULL,
    expected_amount NUMERIC(24,6) NOT NULL,
    counted_amount NUMERIC(24,6) NOT NULL CHECK (counted_amount >= 0),
    variance NUMERIC(24,6) NOT NULL,
    note VARCHAR(500),
    counted_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (branch_id, company_id) REFERENCES branches(id, company_id)
);
CREATE INDEX idx_cash_counts_branch ON cash_counts(company_id, branch_id, created_at DESC);

CREATE TABLE gold_stock_entries (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    branch_id UUID NOT NULL,
    direction VARCHAR(3) NOT NULL CHECK (direction IN ('IN', 'OUT')),
    weight_grams NUMERIC(24,4) NOT NULL CHECK (weight_grams > 0),
    fine_grams NUMERIC(24,10) NOT NULL CHECK (fine_grams > 0),
    entry_type VARCHAR(30) NOT NULL,
    source_type VARCHAR(30),
    source_id UUID,
    reversal_of UUID REFERENCES gold_stock_entries(id),
    reason VARCHAR(500),
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (branch_id, company_id) REFERENCES branches(id, company_id)
);
CREATE INDEX idx_gold_stock_balance ON gold_stock_entries(company_id, branch_id);
CREATE UNIQUE INDEX uq_gold_stock_source ON gold_stock_entries(source_type, source_id, entry_type)
    WHERE source_id IS NOT NULL;
CREATE UNIQUE INDEX uq_gold_stock_reversal ON gold_stock_entries(reversal_of) WHERE reversal_of IS NOT NULL;

-- journaux en ajout seul (fonction créée à l'étape 6A)
CREATE TRIGGER cash_entries_append_only BEFORE UPDATE OR DELETE ON cash_entries
    FOR EACH ROW EXECUTE FUNCTION forbid_change();
CREATE TRIGGER cash_counts_append_only BEFORE UPDATE OR DELETE ON cash_counts
    FOR EACH ROW EXECUTE FUNCTION forbid_change();
CREATE TRIGGER gold_stock_entries_append_only BEFORE UPDATE OR DELETE ON gold_stock_entries
    FOR EACH ROW EXECUTE FUNCTION forbid_change();