, amostra AS (
    SELECT *, coalesce(lucro,preco-taxas-custo) AS ganho
    FROM vendas WHERE preco IS NOT NULL AND custo IS NOT NULL
), margens AS (
    SELECT *,
           sum((ganho*100-preco*:meta)*unidades) OVER (PARTITION BY origem,item,canal) AS saldo_meta
    FROM amostra
), grupos AS (
    SELECT item, origem, canal, (array_agg(nome ORDER BY data_venda DESC,id DESC))[1] AS nome,
           (array_agg(calculo ORDER BY data_venda DESC,id DESC))[1] AS calculo,
           count(*) AS vendas, sum(unidades) AS unidades,
           sum(preco*unidades) AS receita, sum(ganho*unidades) AS lucro,
           sum((preco-taxas-ganho)*unidades) AS custo, bool_and(real) AS reais, bool_or(real) AS algum_real
    FROM margens
    WHERE saldo_meta < 0
       OR ganho*100 < preco*:meta
    GROUP BY item,origem,canal
)
SELECT g.*, h.tipo_anuncio_hist, h.percentual_comissao_hist, h.custo_adicional_plataforma_hist,
       h.percentual_imposto_hist, h.frete_vendedor_hist, h.percentual_afiliado_hist,
       h.tipo_pessoa_shopee_hist,h.mais450_pedidos_shopee_hist,h.frete_gratis_tik_tok_hist,
       h.isencao_comissao_tik_tok_hist,h.faixa_peso_pacote_hist,h.formulario_avancado_hist
FROM grupos g LEFT JOIN calculo_historico h ON h.id=g.calculo AND h.tenant_id=:empresa
WHERE g.lucro*100 < g.receita*:meta
ORDER BY (g.lucro<0) DESC, (g.receita*:meta/100-g.lucro) DESC, origem,item,canal
