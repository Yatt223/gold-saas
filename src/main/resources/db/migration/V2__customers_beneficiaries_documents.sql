-- Clés composites : empêchent un lien entre entreprises différentes
ALTER TABLE branches ADD CONSTRAINT uq_branches_id_company UNIQUE (id, company_id);

CREATE TABLE number_sequences (
    company_id UUID NOT NULL REFERENCES companies(id),
    prefix VARCHAR(10) NOT NULL,
    seq_year INT NOT NULL,
    last_value BIGINT NOT NULL,
    PRIMARY KEY (company_id, prefix, seq_year)
);

CREATE TABLE customers (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    branch_id UUID NOT NULL,
    customer_number VARCHAR(40) NOT NULL,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    date_of_birth DATE,
    nationality VARCHAR(2),
    phone VARCHAR(40),
    email VARCHAR(200),
    address VARCHAR(500),
    id_document_type VARCHAR(40),
    id_document_number VARCHAR(80),
    kyc_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version BIGINT NOT NULL DEFAULT 0,
    UNIQUE (company_id, customer_number),
    UNIQUE (id, company_id),
    FOREIGN KEY (branch_id, company_id) REFERENCES branches(id, company_id)
);
CREATE INDEX idx_customers_company_branch ON customers(company_id, branch_id);
-- Dédoublonnage : même pièce d'identité = même client dans l'entreprise
CREATE UNIQUE INDEX uq_customers_identity
    ON customers(company_id, id_document_type, id_document_number)
    WHERE id_document_number IS NOT NULL;

CREATE TABLE beneficiaries (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    customer_id UUID NOT NULL,
    full_name VARCHAR(200) NOT NULL,
    phone VARCHAR(40),
    email VARCHAR(200),
    country_code VARCHAR(2),
    relationship VARCHAR(60),
    id_document_type VARCHAR(40),
    id_document_number VARCHAR(80),
    verification_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version BIGINT NOT NULL DEFAULT 0,
    UNIQUE (id, company_id),
    FOREIGN KEY (customer_id, company_id) REFERENCES customers(id, company_id)
);
CREATE INDEX idx_beneficiaries_customer ON beneficiaries(company_id, customer_id);

CREATE TABLE documents (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL REFERENCES companies(id),
    branch_id UUID NOT NULL,
    owner_type VARCHAR(20) NOT NULL,
    owner_id UUID NOT NULL,
    document_type VARCHAR(30) NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    storage_key VARCHAR(300) NOT NULL UNIQUE,
    checksum_sha256 VARCHAR(64) NOT NULL,
    uploaded_by UUID NOT NULL REFERENCES users(id),
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (branch_id, company_id) REFERENCES branches(id, company_id)
);
CREATE INDEX idx_documents_owner ON documents(company_id, owner_type, owner_id);