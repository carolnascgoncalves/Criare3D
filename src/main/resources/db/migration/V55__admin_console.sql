CREATE TABLE admin_evento (
    id UUID PRIMARY KEY,
    tenant_id UUID REFERENCES tenant(id),
    ator_id UUID REFERENCES usuario(id),
    tipo VARCHAR(32) NOT NULL,
    titulo VARCHAR(180) NOT NULL,
    detalhes VARCHAR(500),
    criado_em TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_admin_evento_criado_em ON admin_evento (criado_em DESC);
CREATE INDEX idx_admin_evento_tenant_criado_em ON admin_evento (tenant_id, criado_em DESC);

CREATE TABLE admin_empresa_config (
    tenant_id UUID PRIMARY KEY REFERENCES tenant(id) ON DELETE CASCADE,
    notas TEXT NOT NULL DEFAULT '',
    etiquetas JSONB NOT NULL DEFAULT '[]'::jsonb,
    recursos JSONB NOT NULL DEFAULT '{"orcamentos":true,"planejamento":true,"dashboard":true}'::jsonb,
    dashboard JSONB NOT NULL DEFAULT '{"abas":["resumo","vendas","producao"],"formatos":{}}'::jsonb,
    atualizado_em TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE admin_aviso (
    id UUID PRIMARY KEY,
    titulo VARCHAR(120) NOT NULL,
    mensagem VARCHAR(600) NOT NULL,
    ativo BOOLEAN NOT NULL DEFAULT true,
    inicio_em TIMESTAMPTZ NOT NULL,
    fim_em TIMESTAMPTZ,
    criado_por UUID REFERENCES usuario(id),
    criado_em TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_admin_aviso_ativo ON admin_aviso (ativo, inicio_em DESC);
