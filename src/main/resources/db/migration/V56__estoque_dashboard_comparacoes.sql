ALTER TABLE filamento ADD COLUMN estoque_minimo_gramas NUMERIC(12,6);
UPDATE filamento SET estoque_minimo_gramas = peso_rolo_fil * 0.4 WHERE peso_rolo_fil IS NOT NULL;

ALTER TABLE embalagem ADD COLUMN estoque_unidades INTEGER;
ALTER TABLE embalagem ADD COLUMN estoque_minimo_unidades INTEGER;

CREATE TABLE dashboard_snapshot_diario (
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    data_snapshot DATE NOT NULL,
    pedidos_abertos BIGINT NOT NULL DEFAULT 0,
    pecas_estoque BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (tenant_id, data_snapshot)
);
