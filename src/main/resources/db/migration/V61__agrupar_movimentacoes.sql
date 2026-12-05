alter table movimentacao add column operacao_id uuid;
create index idx_movimentacao_tenant_operacao on movimentacao (tenant_id, operacao_id);
