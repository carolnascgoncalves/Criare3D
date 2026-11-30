-- Valores unitários no momento da venda. O lucro gravado já inclui o rateio do lote.
WITH vendas AS (
    SELECT coalesce(h.id_peca_fk,h.id) AS item, 'peca' AS origem, h.nome_peca_hist AS nome,
           CASE WHEN h.plataforma_venda_hist = 'TIKTOK_SHOP' THEN 'TIKTOK'
                ELSE coalesce(h.plataforma_venda_hist,'NENHUMA') END AS canal,
           v.id, v.data_venda, h.id AS calculo, v.unidades-v.unidades_canceladas AS unidades,
           coalesce(v.preco_unitario,h.preco_venda_plataforma_hist,h.preco_sug_hist)
              - coalesce(v.desconto_unitario,0) AS preco,
           coalesce(v.taxas_unitarias,h.taxas_plataforma_hist,0) AS taxas,
           v.lucro_unitario AS lucro, h.custo_total_hist AS custo, v.valores_reais AS real
    FROM venda_calculo v
    JOIN calculo_historico h ON h.id=v.calculo_id AND h.tenant_id=v.tenant_id
    WHERE v.tenant_id=:empresa AND v.data_venda>=:inicio AND v.data_venda<:fim
      AND v.unidades>v.unidades_canceladas
    UNION ALL
    SELECT produto_id, 'produto', nome_produto, 'NENHUMA', id, data_venda, null,
           quantidade-canceladas, preco_unitario, 0, null,
           custo_unitario + custo_embalagem * coalesce(quantidade_embalagens,
               CASE WHEN tipo_embalagem='SEM' THEN 0 ELSE quantidade END) / quantidade, true
    FROM venda_produto_loja
    WHERE tenant_id=:empresa AND data_venda>=:inicio AND data_venda<:fim
      AND quantidade>canceladas AND custo_unitario IS NOT NULL
), amostra AS (
    SELECT *, coalesce(lucro,preco-taxas-custo) AS ganho,
           count(*) OVER (PARTITION BY origem,item,canal) AS registros
    FROM vendas WHERE preco IS NOT NULL AND custo IS NOT NULL
), grupos AS (
    SELECT item, origem, canal, (array_agg(nome ORDER BY data_venda DESC,id DESC))[1] AS nome,
           (array_agg(calculo ORDER BY data_venda DESC,id DESC))[1] AS calculo,
           count(*) AS vendas, sum(unidades) AS unidades,
           sum(preco*unidades) AS receita, sum(ganho*unidades) AS lucro,
           sum((preco-taxas-ganho)*unidades) AS custo, bool_and(real) AS reais, bool_or(real) AS algum_real
    FROM amostra
    WHERE registros>=3 OR ganho<0
    GROUP BY item,origem,canal
)
SELECT g.*, h.tipo_anuncio_hist, h.percentual_comissao_hist, h.custo_adicional_plataforma_hist,
       h.percentual_imposto_hist, h.frete_vendedor_hist, h.percentual_afiliado_hist,
       h.tipo_pessoa_shopee_hist,h.mais450_pedidos_shopee_hist,h.frete_gratis_tik_tok_hist,
       h.isencao_comissao_tik_tok_hist,h.faixa_peso_pacote_hist,h.formulario_avancado_hist
FROM grupos g LEFT JOIN calculo_historico h ON h.id=g.calculo AND h.tenant_id=:empresa
WHERE g.lucro*100 < g.receita*:meta
ORDER BY (g.lucro<0) DESC, (g.receita*:meta/100-g.lucro) DESC, origem,item,canal
