-- Valores unitários no momento da venda. O lucro gravado já inclui o rateio do lote.
WITH vendas AS (
    SELECT coalesce(h.id_peca_fk,h.id) AS item, 'peca' AS origem, h.nome_peca_hist AS nome,
           CASE WHEN h.plataforma_venda_hist = 'TIKTOK_SHOP' THEN 'TIKTOK'
                ELSE coalesce(h.plataforma_venda_hist,'NENHUMA') END AS canal,
           v.id, v.data_venda, h.id AS calculo, v.unidades-v.unidades_canceladas AS unidades,
           coalesce(v.preco_unitario,h.preco_venda_plataforma_hist,h.preco_sug_hist)
              - coalesce(v.desconto_unitario,0) AS preco,
           coalesce(v.taxas_unitarias,h.taxas_plataforma_hist,0) AS taxas,
           v.lucro_unitario AS lucro, h.custo_total_hist AS custo, v.valores_reais AS real,
           h.minutos_maquina_lote_hist::numeric / nullif(h.unidades_hist,0) / 60 AS horas_unidade
    FROM venda_calculo v
    JOIN calculo_historico h ON h.id=v.calculo_id AND h.tenant_id=v.tenant_id
    WHERE v.tenant_id=:empresa AND v.data_venda>=:inicio AND v.data_venda<:fim
      AND v.unidades>v.unidades_canceladas
    UNION ALL
    SELECT produto_id, 'produto', nome_produto, 'NENHUMA', id, data_venda, null,
           quantidade-canceladas, preco_unitario, 0, null,
           custo_unitario + custo_embalagem * coalesce(quantidade_embalagens,
               CASE WHEN tipo_embalagem='SEM' THEN 0 ELSE quantidade END) / quantidade, true, null::numeric
    FROM venda_produto_loja
    WHERE tenant_id=:empresa AND data_venda>=:inicio AND data_venda<:fim
      AND quantidade>canceladas AND custo_unitario IS NOT NULL
)
