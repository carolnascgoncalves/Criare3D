, cobertas AS (
    SELECT *, unidades*coalesce(lucro,preco-taxas-custo) AS ganho
    FROM vendas WHERE custo IS NOT NULL AND preco IS NOT NULL
)
SELECT sum(ganho) AS lucro, 100*sum(ganho)/nullif(sum(unidades*preco),0) AS margem,
       sum(ganho) FILTER (WHERE horas_unidade>0)/nullif(sum(unidades*horas_unidade) FILTER (WHERE horas_unidade>0),0) AS lucro_hora,
       count(*) AS registros, count(*) FILTER (WHERE real) AS registros_reais
FROM cobertas
