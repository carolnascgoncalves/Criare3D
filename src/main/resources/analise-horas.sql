, por_peca AS (
    SELECT item, (array_agg(nome ORDER BY data_venda DESC,id DESC))[1] AS nome,
           count(*) AS registros, bool_and(real) AS reais, sum(unidades * horas_unidade) AS horas,
           sum(unidades * coalesce(lucro,preco-taxas-custo)) AS ganho
    FROM vendas
    WHERE origem='peca' AND horas_unidade>0 AND custo IS NOT NULL AND preco IS NOT NULL
    GROUP BY item
), referencia AS (
    SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY ganho/horas) AS mediana,
           sum(horas) AS total_horas FROM por_peca
)
SELECT item,nome,registros,reais,horas,ganho/horas AS lucro_hora,mediana,
       100*horas/total_horas AS participacao
FROM por_peca CROSS JOIN referencia
WHERE registros>=3 AND mediana>0 AND ganho/horas < mediana/2 AND horas > total_horas*0.15
ORDER BY horas DESC,item
