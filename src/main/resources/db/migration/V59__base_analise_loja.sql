ALTER TABLE configuracao ADD COLUMN margem_meta_percentual NUMERIC(5,2)
    CHECK (margem_meta_percentual >= 0 AND margem_meta_percentual < 100);

CREATE TABLE analise_insight (
    id BIGSERIAL PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id),
    regra VARCHAR(60) NOT NULL,
    chave_objeto VARCHAR(120) NOT NULL,
    prioridade SMALLINT NOT NULL,
    payload JSONB NOT NULL,
    estado VARCHAR(12) NOT NULL DEFAULT 'novo',
    adiado_ate DATE,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, regra, chave_objeto)
);
