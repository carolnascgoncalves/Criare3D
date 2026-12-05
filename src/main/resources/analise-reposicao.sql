WITH reservas AS (
    SELECT lote, sum(quantidade) AS reservadas FROM (
        SELECT lote_estoque_id AS lote,reserva_estoque AS quantidade FROM item_pedido WHERE tenant_id=:empresa AND reserva_estoque>0
        UNION ALL
        SELECT lote_producao_id,reserva_producao AS quantidade FROM item_pedido WHERE tenant_id=:empresa AND reserva_producao>0
    ) r GROUP BY lote
), lotes AS (
    SELECT coalesce(h.id_peca_fk,h.id) AS item,h.nome_peca_hist AS nome,
           h.custo_total_hist AS custo,
           h.unidades_hist-h.unidades_vendidas_hist-coalesce(r.reservadas,0) AS saldo
    FROM calculo_historico h LEFT JOIN reservas r ON r.lote=h.id
    WHERE h.tenant_id=:empresa AND h.produzido_hist
), estoque AS (
    SELECT item, sum(greatest(saldo,0)) AS saldo_disponivel FROM lotes GROUP BY item
), vendas_recentes AS (
    SELECT coalesce(h.id_peca_fk,h.id) AS item,
           (array_agg(h.nome_peca_hist ORDER BY v.data_venda DESC,v.id DESC))[1] AS nome,
           sum(v.unidades-v.unidades_canceladas) AS vendidas_14d
    FROM venda_calculo v
    JOIN calculo_historico h ON v.calculo_id=h.id AND h.tenant_id=v.tenant_id
    WHERE v.tenant_id=:empresa AND v.unidades>v.unidades_canceladas
      AND v.data_venda>=:corte AND v.data_venda<:fim
    GROUP BY coalesce(h.id_peca_fk,h.id)
)
SELECT v.item,v.nome,v.vendidas_14d,coalesce(e.saldo_disponivel,0) AS saldo_disponivel,true AS alerta_reposicao
FROM vendas_recentes v LEFT JOIN estoque e ON e.item=v.item
WHERE coalesce(e.saldo_disponivel,0)<v.vendidas_14d
ORDER BY v.vendidas_14d-coalesce(e.saldo_disponivel,0) DESC,v.item
