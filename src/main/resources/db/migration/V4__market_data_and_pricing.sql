CREATE TABLE market_rates (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    kind VARCHAR(20) NOT NULL,
    currency VARCHAR(3) NOT NULL,          -- or : devise du cours ; change : devise de base (1 base = valeur quote)
    quote_currency VARCHAR(3),             -- change uniquement
    unit VARCHAR(20),                      -- or uniquement
    rate_value NUMERIC(28,10) NOT NULL CHECK (rate_value > 0),
    source VARCHAR(200) NOT NULL,
    published_at TIMESTAMPTZ NOT NULL,
    valid_until TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewed_by UUID REFERENCES users(id),
    reviewed_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0,
    CHECK (valid_until > published_at),
    CHECK (
        (kind = 'GOLD_PRICE' AND unit IS NOT NULL AND quote_currency IS NULL)
        OR (kind = 'FX_RATE' AND unit IS NULL AND quote_currency IS NOT NULL AND quote_currency <> currency)
    )
);
CREATE INDEX idx_market_rates_lookup ON market_rates(company_id, kind, status, currency, published_at DESC);

CREATE TABLE commission_policies (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    branch_id UUID,                        -- NULL = politique par défaut de l'entreprise
    service_type VARCHAR(20) NOT NULL,
    rate_percent NUMERIC(7,4) NOT NULL CHECK (rate_percent >= 0 AND rate_percent <= 100),
    mode VARCHAR(20) NOT NULL,
    valid_from TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (branch_id, company_id) REFERENCES branches(id, company_id)
);
CREATE INDEX idx_commission_lookup ON commission_policies(company_id, service_type, valid_from DESC);