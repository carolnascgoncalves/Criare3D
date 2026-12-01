WITH reservas AS (
    SELECT lote, sum(quantidade) AS reservadas FROM (
        SELECT lote_estoque_id AS lote,reserva_estoque AS quantidade FROM item_pedido WHERE tenant_id=:empresa AND reserva_estoque>0
        UNION ALL
        SELECT lote_producao_id,reserva_producao FROM item_pedido WHERE tenant_id=:empresa AND reserva_producao>0
    ) r GROUP BY lote
), lotes AS (
    SELECT coalesce(h.id_peca_fk,h.id) AS item,h.id,h.nome_peca_hist AS nome,
           h.data_producao_hist AS produzido,h.custo_total_hist AS custo,
           h.unidades_hist-h.unidades_vendidas_hist-coalesce(r.reservadas,0) AS saldo
    FROM calculo_historico h LEFT JOIN reservas r ON r.lote=h.id
    WHERE h.tenant_id=:empresa AND h.produzido_hist
), recentes AS (
    SELECT DISTINCT coalesce(h.id_peca_fk,h.id) AS item FROM venda_calculo v
    JOIN calculo_historico h ON v.calculo_id=h.id AND h.tenant_id=v.tenant_id
    WHERE v.tenant_id=:empresa AND v.unidades>v.unidades_canceladas AND v.data_venda>=:corte
)
SELECT item,(array_agg(nome ORDER BY produzido DESC,id DESC))[1] AS nome,
       sum(saldo) AS unidades,sum(custo*saldo) AS valor
FROM lotes
WHERE saldo>0 AND custo>0 AND produzido<:corte AND NOT EXISTS (SELECT 1 FROM recentes r WHERE r.item=lotes.item)
GROUP BY item ORDER BY valor DESC,item
