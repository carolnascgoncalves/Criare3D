-- Execute no Query Tool do pgAdmin e exporte a coluna relatorio.
-- Fotografia dos registros da loja teste nos últimos 30 dias completos.
WITH periodo AS (
    SELECT (CURRENT_TIMESTAMP AT TIME ZONE 'America/Sao_Paulo')::date AS fim_exclusivo
), loja AS (
    SELECT id FROM tenant WHERE slug = 'teste'
), pecas AS (
    SELECT v.id, v.data_venda, v.calculo_id, h.id_peca_fk, h.nome_peca_hist,
           v.unidades, v.unidades_canceladas, v.preco_unitario, v.desconto_unitario,
           v.taxas_unitarias, v.lucro_unitario, v.valores_reais,
           h.custo_total_hist, h.preco_sug_hist, h.preco_venda_plataforma_hist,
           h.taxas_plataforma_hist, h.plataforma_venda_hist, h.tipo_anuncio_hist,
           h.percentual_comissao_hist, h.custo_adicional_plataforma_hist,
           h.percentual_imposto_hist, h.frete_vendedor_hist, h.percentual_afiliado_hist,
           h.tipo_pessoa_shopee_hist, h.mais450_pedidos_shopee_hist,
           h.frete_gratis_tik_tok_hist, h.isencao_comissao_tik_tok_hist,
           h.faixa_peso_pacote_hist, h.formulario_avancado_hist
    FROM loja JOIN venda_calculo v ON v.tenant_id = loja.id
    JOIN calculo_historico h ON h.id = v.calculo_id AND h.tenant_id = loja.id
    CROSS JOIN periodo p
    WHERE v.data_venda >= p.fim_exclusivo - 30 AND v.data_venda < p.fim_exclusivo
), produtos AS (
    SELECT v.id, v.data_venda, v.produto_id, v.nome_produto, v.quantidade,
           v.canceladas, v.preco_unitario, v.custo_unitario, v.tipo_embalagem,
           v.custo_embalagem, v.quantidade_embalagens
    FROM loja JOIN venda_produto_loja v ON v.tenant_id = loja.id CROSS JOIN periodo p
    WHERE v.data_venda >= p.fim_exclusivo - 30 AND v.data_venda < p.fim_exclusivo
)
SELECT jsonb_build_object(
    'loja', 'teste', 'encontrada', EXISTS (SELECT 1 FROM loja),
    'inicio', fim_exclusivo - 30, 'fim', fim_exclusivo - 1,
    'meta_cadastrada', (SELECT to_jsonb(c)->'margem_meta_percentual'
                        FROM configuracao c JOIN loja ON loja.id = c.tenant_id),
    'vendas_pecas', COALESCE((SELECT jsonb_agg(to_jsonb(v) ORDER BY data_venda, id) FROM pecas v), '[]'::jsonb),
    'vendas_produtos', COALESCE((SELECT jsonb_agg(to_jsonb(v) ORDER BY data_venda, id) FROM produtos v), '[]'::jsonb)
) AS relatorio
FROM periodo;
