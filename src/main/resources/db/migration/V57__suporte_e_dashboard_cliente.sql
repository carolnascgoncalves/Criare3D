ALTER TABLE admin_empresa_config
    ALTER COLUMN recursos SET DEFAULT '{"orcamentos":true,"planejamento":true,"dashboard":true,"dashboard-personalizado":false}'::jsonb;

UPDATE admin_empresa_config
SET recursos = recursos || '{"dashboard-personalizado":false}'::jsonb
WHERE NOT (recursos ? 'dashboard-personalizado');

CREATE TABLE suporte_chamado (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    usuario_id UUID REFERENCES usuario(id) ON DELETE SET NULL,
    email VARCHAR(254) NOT NULL,
    categoria VARCHAR(24) NOT NULL,
    descricao VARCHAR(4000) NOT NULL,
    versao_app VARCHAR(30),
    plataforma VARCHAR(30),
    tela VARCHAR(180),
    anexo BYTEA,
    anexo_tipo VARCHAR(40),
    status VARCHAR(20) NOT NULL DEFAULT 'aberto',
    criado_em TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_suporte_chamado_criado_em ON suporte_chamado (criado_em DESC);
CREATE INDEX idx_suporte_chamado_tenant_criado_em ON suporte_chamado (tenant_id, criado_em DESC);
