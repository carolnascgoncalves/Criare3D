package br.com.criare3d.repository;

import br.com.criare3d.dto.*;
import br.com.criare3d.models.CalculoHistorico;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CalculoHistoricoRepository extends JpaRepository<CalculoHistorico, UUID> {
    @Query("""
        select coalesce((select sum(c.valor) from CustoPersonalizado c
                         where c.calculo = h and c.cancelado = false), 0)
             + coalesce((select sum(f.custoMaterial) from FalhaProducao f
                         where f.calculo = h and f.cancelada = false), 0)
        from CalculoHistorico h where h.id = :id
        """)
    BigDecimal totalAdicionalDoLote(@Param("id") UUID id);

    interface UsoEmbalagem {
        UUID getEmbalagemId();

        Long getUsos();
    }

    @Query("select h.embalagem.id as embalagemId, count(h) as usos from CalculoHistorico h where h.embalagem.id in :ids group by h.embalagem.id")
    List<UsoEmbalagem> contarUsosEmbalagens(@Param("ids") Collection<UUID> ids);

    interface PrecoPeca {
        UUID getPecaId();

        BigDecimal getPreco();
    }

    @Query("""
        select h.peca.id as pecaId, h.precoSugerido as preco from CalculoHistorico h
        where h.peca.id in :ids and h.dataCalculo =
          (select max(c.dataCalculo) from CalculoHistorico c where c.peca=h.peca)
        order by h.id
        """)
    List<PrecoPeca> ultimosPrecosPecas(@Param("ids") Collection<UUID> ids);

    interface FluxoProducao {
        Long getCalculadas();

        Long getProduzidas();

        Long getVendidas();
    }

    @Query("""
        select coalesce(sum(h.unidades),0) as calculadas,
          coalesce(sum(case when h.produzido=true then h.unidades else 0 end),0) as produzidas,
          coalesce(sum(case when h.produzido=true then h.unidadesVendidas else 0 end),0) as vendidas
        from CalculoHistorico h where h.dataCalculo>=:inicio and h.dataCalculo<:fim
        """)
    FluxoProducao resumirFluxoProducao(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    Optional<CalculoHistorico> findFirstByPeca_IdOrderByDataCalculoDesc(UUID pecaId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT h FROM CalculoHistorico h WHERE h.id = :id")
    Optional<CalculoHistorico> bloquearPorId(@Param("id") UUID id);


    @Query("SELECT COALESCE(SUM(h.minutosMaquinaLote), 0) FROM CalculoHistorico h " +
        "WHERE h.produzido = true AND h.dataProducao >= :inicio")
    Long somarMinutosMaquinaProduzidosDesde(@Param("inicio") LocalDateTime inicio);

    @Query("SELECT COALESCE(SUM(h.minutosMaquinaLote), 0) FROM CalculoHistorico h " +
        "WHERE h.produzido = true AND h.dataProducao >= :inicio AND h.impressora.id = :impressoraId")
    Long somarMinutosMaquinaProduzidosDaImpressoraDesde(
        @Param("inicio") LocalDateTime inicio, @Param("impressoraId") UUID impressoraId);

    @Query(value = """
        SELECT
          COALESCE(SUM(h.unidades_hist) FILTER (WHERE h.data_hist >= :inicio AND h.data_hist < :fim), 0) AS "calculadas",
          COALESCE(SUM(h.unidades_hist) FILTER (WHERE h.produzido_hist = TRUE AND h.data_producao_hist >= :inicio AND h.data_producao_hist < :fim), 0) AS "produzidas",
          COALESCE((SELECT SUM((v.unidades - v.unidades_canceladas)) FROM venda_calculo v WHERE v.tenant_id = :tenantId
              AND v.data_venda >= :inicio AND v.data_venda < :fim), 0) AS "vendidas",
          COALESCE((SELECT SUM(COALESCE(v.lucro_unitario, ch.lucro_liquido_hist) * (v.unidades - v.unidades_canceladas)) FROM venda_calculo v
              JOIN calculo_historico ch ON ch.tenant_id = v.tenant_id AND ch.id = v.calculo_id
              LEFT JOIN pedido_orcamento p ON p.id = v.pedido_id AND p.tenant_id = v.tenant_id
              WHERE v.tenant_id = :tenantId AND (CASE WHEN v.pedido_id IS NULL THEN v.data_venda ELSE p.pago_em END) >= :inicio AND (CASE WHEN v.pedido_id IS NULL THEN v.data_venda ELSE p.pago_em END) < :fim), 0) AS "lucro",
          COALESCE((SELECT SUM((CASE WHEN ch.minutos_maquina_lote_hist > 0 THEN ch.minutos_maquina_lote_hist
              ELSE (ch.temp_hist + COALESCE(ch.tempo_aquecimento_hist, 0)) * ch.fornadas_hist END)
              * (v.unidades - v.unidades_canceladas)::numeric / NULLIF(ch.unidades_hist, 0)) FROM venda_calculo v
              JOIN calculo_historico ch ON ch.tenant_id = v.tenant_id AND ch.id = v.calculo_id
              LEFT JOIN pedido_orcamento p ON p.id = v.pedido_id AND p.tenant_id = v.tenant_id
              WHERE v.tenant_id = :tenantId AND (CASE WHEN v.pedido_id IS NULL THEN v.data_venda ELSE p.pago_em END) >= :inicio AND (CASE WHEN v.pedido_id IS NULL THEN v.data_venda ELSE p.pago_em END) < :fim), 0) AS "minutosVendidos",
          COALESCE(SUM(CASE WHEN h.minutos_maquina_lote_hist > 0 THEN h.minutos_maquina_lote_hist
              ELSE (h.temp_hist + COALESCE(h.tempo_aquecimento_hist, 0)) * h.fornadas_hist END)
              FILTER (WHERE h.produzido_hist = TRUE AND h.data_producao_hist >= :inicio AND h.data_producao_hist < :fim), 0) AS "minutosProduzidos",
          COALESCE(SUM(h.gramas_totais_lote_hist)
              FILTER (WHERE h.produzido_hist = TRUE AND h.data_producao_hist >= :inicio AND h.data_producao_hist < :fim), 0) AS "gramasFilamento"
        FROM calculo_historico h
        WHERE h.tenant_id = :tenantId
          AND h.id IN (
              SELECT c.id FROM calculo_historico c WHERE c.tenant_id = :tenantId
                  AND c.data_hist >= :inicio AND c.data_hist < :fim
              UNION
              SELECT c.id FROM calculo_historico c WHERE c.tenant_id = :tenantId
                  AND c.produzido_hist = TRUE AND c.data_producao_hist >= :inicio AND c.data_producao_hist < :fim
          )
        """, nativeQuery = true)
    DashboardResumoProjection resumirDashboard(@Param("tenantId") UUID tenantId,
                                               @Param("inicio") LocalDateTime inicio,
                                               @Param("fim") LocalDateTime fim);

    @Query(value = """
        SELECT CAST(h.data_producao_hist AS date) AS dia, COALESCE(SUM(h.unidades_hist), 0) AS unidades
        FROM calculo_historico h
        WHERE h.tenant_id = :tenantId
          AND h.produzido_hist = TRUE
          AND h.data_producao_hist >= :inicio
          AND h.data_producao_hist < :fim
        GROUP BY CAST(h.data_producao_hist AS date)
        ORDER BY CAST(h.data_producao_hist AS date)
        """, nativeQuery = true)
    List<Object[]> somarProducaoPorDia(@Param("tenantId") UUID tenantId,
                                      @Param("inicio") LocalDateTime inicio,
                                      @Param("fim") LocalDateTime fim);

    @Query("""
        SELECT item.filamento.id, COUNT(DISTINCT item.calculoHistorico.id)
        FROM ItemCalculoHistorico item
        WHERE item.filamento IS NOT NULL
        GROUP BY item.filamento.id
        """)
    List<Object[]> contarUsosDeFilamentosEmItens();

    @Query("""
        SELECT h.filamento.id, COUNT(h)
        FROM CalculoHistorico h
        WHERE h.filamento IS NOT NULL
          AND h.itensFilamento IS EMPTY
        GROUP BY h.filamento.id
        """)
    List<Object[]> contarUsosDeFilamentosSimples();

    @Query("""
        SELECT DISTINCT CASE
            WHEN item.filamento.id IN :filamentoIds THEN item.filamento.id
            ELSE h.filamento.id
        END
        FROM CalculoHistorico h
        LEFT JOIN h.itensFilamento item
        WHERE h.produzido = true
          AND (h.filamento.id IN :filamentoIds OR item.filamento.id IN :filamentoIds)
        """)
    List<UUID> buscarIdsFilamentoComHistoricoProduzido(
        @Param("filamentoIds") List<UUID> filamentoIds
    );

    @Query("""
        SELECT DISTINCT CASE
            WHEN item.filamento.id IN :filamentoIds THEN item.filamento.id
            ELSE h.filamento.id
        END
        FROM CalculoHistorico h
        LEFT JOIN h.itensFilamento item
        WHERE (h.filamento.id IN :filamentoIds OR item.filamento.id IN :filamentoIds)
        """)
    List<UUID> buscarIdsFilamentoComHistorico(
        @Param("filamentoIds") List<UUID> filamentoIds
    );

    @Query("""
        SELECT DISTINCT h.peca.id FROM CalculoHistorico h
        WHERE h.peca.id IN :ids
        """)
    List<UUID> buscarIdsPecaComHistorico(@Param("ids") List<UUID> ids);

    @Query("""
        SELECT DISTINCT h.impressora.id FROM CalculoHistorico h
        WHERE h.impressora.id IN :ids
        """)
    List<UUID> buscarIdsImpressoraComHistorico(@Param("ids") List<UUID> ids);

    @Query("""
        SELECT DISTINCT h.embalagem.id FROM CalculoHistorico h
        WHERE h.embalagem.id IN :ids
        """)
    List<UUID> buscarIdsEmbalagemComHistorico(@Param("ids") List<UUID> ids);

    @Query("""
        SELECT new br.com.criare3d.dto.CalculoRecenteResponse(
            h.id, h.nomePeca, h.custoTotal, h.precoSugerido,
            h.plataformaVenda, h.produzido, h.vendido, h.unidades
        )
        FROM CalculoHistorico h
        ORDER BY h.dataCalculo DESC
        """)
    List<CalculoRecenteResponse> buscarCalculosRecentes(
        Pageable pageable);

    @Query("""
        SELECT new br.com.criare3d.dto.HistoricoExportacaoResponse(
            h.nomePeca, h.dataCalculo, h.plataformaVenda, h.custoTotal,
            COALESCE(h.precoVendaPlataforma, h.precoSugerido), h.lucroLiquido,
            h.produzido, h.vendido, h.unidades, h.fornadas
        )
        FROM CalculoHistorico h
        ORDER BY h.dataCalculo DESC
        """)
    List<HistoricoExportacaoResponse> buscarHistoricoParaExportacao();

    @Query("SELECT COALESCE(SUM(h.unidades), 0) FROM CalculoHistorico h WHERE h.produzido = true")
    long contarUnidadesProduzidas();

    @Query("SELECT COALESCE(SUM(h.unidadesVendidas), 0) FROM CalculoHistorico h")
    long contarUnidadesVendidas();

    @Query("SELECT COALESCE(SUM(h.unidadesVendidas), 0) FROM CalculoHistorico h")
    long somarUnidadesVendidas();

    @Query("SELECT COALESCE(SUM(h.unidades - h.unidadesVendidas), 0) FROM CalculoHistorico h WHERE h.produzido = true")
    long contarUnidadesEmEstoque();

    @Query("SELECT COALESCE(SUM(h.unidades), 0) FROM CalculoHistorico h WHERE h.produzido = false AND h.vendido = false")
    long contarUnidadesParaProduzir();

    @Query("SELECT COALESCE(SUM(h.custoTotal * (h.unidades - h.unidadesVendidas)), 0) FROM CalculoHistorico h WHERE h.produzido = true AND h.unidadesVendidas < h.unidades")
    BigDecimal somarCustoUnidadesEmEstoque();

    @Query(value = "SELECT COALESCE(SUM((v.unidades - v.unidades_canceladas)), 0) FROM venda_calculo v WHERE v.tenant_id = :tenantId AND v.data_venda >= :inicio AND v.data_venda < :fim", nativeQuery = true)
    long contarUnidadesVendidasEntre(@Param("inicio") LocalDateTime inicio,
                                     @Param("fim") LocalDateTime fim,
                                     @Param("tenantId") UUID tenantId);

    @Query(value = "SELECT COUNT(DISTINCT v.calculo_id) FROM venda_calculo v WHERE v.unidades > v.unidades_canceladas AND v.tenant_id = :tenantId AND v.data_venda >= :inicio AND v.data_venda < :fim", nativeQuery = true)
    long contarLotesVendidosEntre(@Param("inicio") LocalDateTime inicio,
                                  @Param("fim") LocalDateTime fim,
                                  @Param("tenantId") UUID tenantId);

    @Query("""
        SELECT COALESCE(SUM(COALESCE(v.lucroUnitario, h.lucroLiquido) * (v.unidades - v.unidadesCanceladas)), 0)
        FROM VendaCalculo v JOIN v.calculo h LEFT JOIN PedidoOrcamento p ON p.id = v.pedidoId
        WHERE (CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END) >= :inicio AND (CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END) < :fim
          AND COALESCE(v.lucroUnitario, h.lucroLiquido) IS NOT NULL
        """)
    BigDecimal somarLucroVendidoEntre(@Param("inicio") LocalDateTime inicio,
                                      @Param("fim") LocalDateTime fim);

    @Query("""
        SELECT YEAR((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END)), MONTH((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END)), DAY((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END)),
               COALESCE(SUM(COALESCE(v.lucroUnitario, h.lucroLiquido) * (v.unidades - v.unidadesCanceladas)), 0)
        FROM VendaCalculo v JOIN v.calculo h LEFT JOIN PedidoOrcamento p ON p.id = v.pedidoId
        WHERE (CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END) >= :inicio AND (CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END) < :fim AND COALESCE(v.lucroUnitario, h.lucroLiquido) IS NOT NULL
        GROUP BY YEAR((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END)), MONTH((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END)), DAY((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END))
        ORDER BY YEAR((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END)), MONTH((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END)), DAY((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END))
        """)
    List<Object[]> somarLucroVendidoPorDia(@Param("inicio") LocalDateTime inicio,
                                           @Param("fim") LocalDateTime fim);

    @Query("""
        SELECT MIN((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END))
        FROM VendaCalculo v JOIN v.calculo h LEFT JOIN PedidoOrcamento p ON p.id = v.pedidoId
        WHERE v.unidades > v.unidadesCanceladas AND COALESCE(v.lucroUnitario, h.lucroLiquido) IS NOT NULL
        """)
    LocalDateTime primeiraVendaComLucro();

    @Query("""
        SELECT COALESCE(h.plataformaVenda, 'NENHUMA'), COALESCE(SUM(COALESCE(v.lucroUnitario, h.lucroLiquido) * (v.unidades - v.unidadesCanceladas)), 0), COALESCE(SUM((v.unidades - v.unidadesCanceladas)), 0)
        FROM VendaCalculo v JOIN v.calculo h LEFT JOIN PedidoOrcamento p ON p.id = v.pedidoId
        WHERE (CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END) >= :inicio
        GROUP BY COALESCE(h.plataformaVenda, 'NENHUMA')
        """)
    List<Object[]> somarLucroPorPlataformaDesde(@Param("inicio") LocalDateTime inicio);

    @Query(value = """
        SELECT COALESCE(NULLIF(BTRIM(ch.categoria_peca_hist), ''), 'Sem categoria') AS categoria,
               COALESCE(SUM((v.unidades - v.unidades_canceladas)), 0) AS unidades,
               COALESCE(SUM(COALESCE(v.lucro_unitario, ch.lucro_liquido_hist) * (v.unidades - v.unidades_canceladas)), 0) AS lucro
        FROM venda_calculo v
        JOIN calculo_historico ch ON ch.tenant_id = v.tenant_id AND ch.id = v.calculo_id
              LEFT JOIN pedido_orcamento p ON p.id = v.pedido_id AND p.tenant_id = v.tenant_id
        WHERE v.tenant_id = :tenantId
          AND (CASE WHEN v.pedido_id IS NULL THEN v.data_venda ELSE p.pago_em END) >= :inicio AND (CASE WHEN v.pedido_id IS NULL THEN v.data_venda ELSE p.pago_em END) < :fim
          AND v.unidades > v.unidades_canceladas
        GROUP BY COALESCE(NULLIF(BTRIM(ch.categoria_peca_hist), ''), 'Sem categoria')
        ORDER BY unidades DESC, categoria
        """, nativeQuery = true)
    List<Object[]> somarVendasPorCategoria(@Param("tenantId") UUID tenantId,
                                           @Param("inicio") LocalDateTime inicio,
                                           @Param("fim") LocalDateTime fim);

    @Query("""
        SELECT YEAR((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END)), MONTH((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END)), COALESCE(SUM(COALESCE(v.lucroUnitario, h.lucroLiquido) * (v.unidades - v.unidadesCanceladas)), 0)
        FROM VendaCalculo v JOIN v.calculo h LEFT JOIN PedidoOrcamento p ON p.id = v.pedidoId
        WHERE (CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END) >= :inicio AND (CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END) < :fim AND COALESCE(v.lucroUnitario, h.lucroLiquido) IS NOT NULL
        GROUP BY YEAR((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END)), MONTH((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END))
        ORDER BY YEAR((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END)), MONTH((CASE WHEN v.pedidoId IS NULL THEN v.dataVenda ELSE p.pagoEm END))
        """)
    List<Object[]> somarLucroVendidoPorMes(@Param("inicio") LocalDateTime inicio,
                                           @Param("fim") LocalDateTime fim);

    @Query("""
        SELECT COALESCE(SUM((h.custoFilamento + h.custoPurga) * h.unidades), 0), COALESCE(SUM(h.custoEnergia * h.unidades), 0),
               COALESCE(SUM(h.custoEmbalagem * h.unidades), 0), COALESCE(SUM(h.custoMaoObra * h.unidades), 0),
               COALESCE(SUM(h.custoDepreciacao * h.unidades), 0), COALESCE(SUM(h.custoManutencao * h.unidades), 0),
               COALESCE(SUM(h.custoFalha * h.unidades), 0)
        FROM CalculoHistorico h
        WHERE h.produzido = true AND h.dataProducao >= :inicio AND h.dataProducao < :fim
        """)
    List<Object[]> somarComposicaoCustosProduzidosEntre(@Param("inicio") LocalDateTime inicio,
                                                        @Param("fim") LocalDateTime fim);

    @Query("""
        SELECT h.nomeImpressora, COALESCE(SUM(CASE WHEN h.minutosMaquinaLote > 0 THEN h.minutosMaquinaLote
            ELSE (h.tempoImpressaoMinutos + h.tempoAquecimentoMinutos) * h.fornadas END), 0), COALESCE(SUM(h.unidades), 0)
        FROM CalculoHistorico h
        WHERE h.produzido = true AND h.dataProducao >= :inicio
        GROUP BY h.nomeImpressora
        ORDER BY SUM(CASE WHEN h.minutosMaquinaLote > 0 THEN h.minutosMaquinaLote
            ELSE (h.tempoImpressaoMinutos + h.tempoAquecimentoMinutos) * h.fornadas END) DESC
        """)
    List<Object[]> somarHorasPorImpressoraDesde(@Param("inicio") LocalDateTime inicio);

    @Query("""
        SELECT h.nomePeca, SUM(v.unidades-v.unidadesCanceladas),
               SUM(COALESCE(v.lucroUnitario,h.lucroLiquido)*(v.unidades-v.unidadesCanceladas))
        FROM VendaCalculo v JOIN v.calculo h
        WHERE v.dataVenda>=:inicio AND v.dataVenda<:fim AND v.unidades>v.unidadesCanceladas
        GROUP BY h.nomePeca ORDER BY SUM(v.unidades-v.unidadesCanceladas) DESC
        """)
    List<Object[]> topPecasVendidas(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim,
                                    org.springframework.data.domain.Pageable pageable);

    @Query("""
        SELECT h.nomePeca, SUM(v.unidades-v.unidadesCanceladas),
               SUM(COALESCE(v.lucroUnitario,h.lucroLiquido)*(v.unidades-v.unidadesCanceladas))
        FROM VendaCalculo v JOIN v.calculo h
        WHERE v.dataVenda>=:inicio AND v.dataVenda<:fim AND v.unidades>v.unidadesCanceladas
        GROUP BY h.nomePeca ORDER BY SUM(COALESCE(v.lucroUnitario,h.lucroLiquido)*(v.unidades-v.unidadesCanceladas)) DESC
        """)
    List<Object[]> topPecasLucrativas(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim,
                                      org.springframework.data.domain.Pageable pageable);

    @Query("""
        SELECT YEAR(v.dataVenda), MONTH(v.dataVenda),
               SUM(v.unidades-v.unidadesCanceladas),
               SUM(COALESCE(v.precoUnitario,h.precoVendaPlataforma,h.precoSugerido)*(v.unidades-v.unidadesCanceladas))
        FROM VendaCalculo v JOIN v.calculo h
        WHERE v.dataVenda>=:inicio AND v.dataVenda<:fim AND v.unidades>v.unidadesCanceladas
        GROUP BY YEAR(v.dataVenda), MONTH(v.dataVenda)
        ORDER BY YEAR(v.dataVenda), MONTH(v.dataVenda)
        """)
    List<Object[]> vendasPorMes(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    @Query("""
        SELECT COALESCE(h.plataformaVenda,'NENHUMA'), SUM(v.taxasUnitarias*(v.unidades-v.unidadesCanceladas)),
               SUM(COALESCE(v.lucroUnitario,h.lucroLiquido)*(v.unidades-v.unidadesCanceladas))
        FROM VendaCalculo v JOIN v.calculo h
        WHERE v.dataVenda>=:inicio AND v.dataVenda<:fim AND v.unidades>v.unidadesCanceladas
        GROUP BY COALESCE(h.plataformaVenda,'NENHUMA') ORDER BY SUM(v.taxasUnitarias*(v.unidades-v.unidadesCanceladas)) DESC
        """)
    List<Object[]> taxasPorPlataforma(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    @Query("""
        SELECT h.nomePeca, SUM(h.unidades-h.unidadesVendidas), MAX(h.dataProducao)
        FROM CalculoHistorico h
        WHERE h.produzido=true AND h.unidades>h.unidadesVendidas
        GROUP BY h.nomePeca ORDER BY MAX(h.dataProducao)
        """)
    List<Object[]> pecasParadas(org.springframework.data.domain.Pageable pageable);

    @Query("""
        SELECT COALESCE(i.corFilamento,i.nomeFilamento), SUM((i.quantidadeFilamentoGramas+i.purgaGramas)*h.unidades),
               COALESCE(i.codigoCor, f.codigoCor)
        FROM CalculoHistorico h JOIN h.itensFilamento i LEFT JOIN i.filamento f
        WHERE h.produzido=true AND h.dataProducao>=:inicio AND h.dataProducao<:fim
        GROUP BY COALESCE(i.corFilamento,i.nomeFilamento), COALESCE(i.codigoCor, f.codigoCor)
        ORDER BY SUM((i.quantidadeFilamentoGramas+i.purgaGramas)*h.unidades) DESC
        """)
    List<Object[]> consumoFilamentoPorCor(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    @Query(value = """
        SELECT COUNT(DISTINCT COALESCE(v.pedido_id::text,v.id::text)),
               COALESCE(SUM(v.preco_unitario*(v.unidades-v.unidades_canceladas)),0),
               COALESCE(SUM(COALESCE(v.lucro_unitario,ch.lucro_liquido_hist)*(v.unidades-v.unidades_canceladas)),0),
               COALESCE(SUM(COALESCE(v.taxas_unitarias,0)*(v.unidades-v.unidades_canceladas)),0)
        FROM venda_calculo v JOIN calculo_historico ch ON ch.tenant_id=v.tenant_id AND ch.id=v.calculo_id
        WHERE v.tenant_id=:tenantId AND v.data_venda>=:inicio AND v.data_venda<:fim
          AND v.pedido_id IS NULL AND v.unidades>v.unidades_canceladas
        """, nativeQuery = true)
    Object[] resumoVendasParaWidgets(@Param("tenantId") UUID tenantId, @Param("inicio") LocalDateTime inicio,
                                    @Param("fim") LocalDateTime fim);

    @Query(value = """
        SELECT new br.com.criare3d.dto.HistoricoListaResponse(
            h.id, h.nomePeca, h.dataCalculo, h.plataformaVenda,
            h.precoVendaPlataforma, h.precoSugerido, h.produzido, h.vendido,
            h.temFoto, h.unidades, h.custoTotal, h.lucroLiquido, h.dataVenda, h.unidadesVendidas
        )
        FROM CalculoHistorico h
        WHERE (:nome = '' OR LOWER(h.nomePeca) LIKE LOWER(CONCAT(CONCAT('%', :nome), '%')))
          AND (:filtrarData = false OR (h.dataCalculo >= :inicio AND h.dataCalculo < :fim))
          AND (
              :plataforma = ''
              OR (:plataforma = 'SEM_PLATAFORMA' AND (h.plataformaVenda IS NULL OR h.plataformaVenda = 'NENHUMA'))
              OR h.plataformaVenda = :plataforma
          )
          AND (:filtrarProduzido = false OR h.produzido = :valorProduzido)
          AND (:filtrarVendido = false OR (:valorVendido = true AND h.unidadesVendidas > 0) OR (:valorVendido = false AND h.unidadesVendidas = 0))
          AND (:statusLote = '' OR
               (:statusLote = 'PARA_PRODUZIR' AND h.produzido = false AND h.unidadesVendidas = 0) OR
               (:statusLote = 'ESTOQUE' AND h.produzido = true AND h.unidadesVendidas < h.unidades) OR
               (:statusLote = 'VENDIDOS' AND h.unidadesVendidas > 0))
          AND (:excluirLotesPedido = false OR NOT EXISTS (
                SELECT i.id FROM ItemPedido i WHERE i.loteProducao = h))
        """,
        countQuery = """
            SELECT COUNT(h)
            FROM CalculoHistorico h
            WHERE (:nome = '' OR LOWER(h.nomePeca) LIKE LOWER(CONCAT(CONCAT('%', :nome), '%')))
              AND (:filtrarData = false OR (h.dataCalculo >= :inicio AND h.dataCalculo < :fim))
              AND (
                  :plataforma = ''
                  OR (:plataforma = 'SEM_PLATAFORMA' AND (h.plataformaVenda IS NULL OR h.plataformaVenda = 'NENHUMA'))
                  OR h.plataformaVenda = :plataforma
              )
              AND (:filtrarProduzido = false OR h.produzido = :valorProduzido)
              AND (:filtrarVendido = false OR (:valorVendido = true AND h.unidadesVendidas > 0) OR (:valorVendido = false AND h.unidadesVendidas = 0))
              AND (:statusLote = '' OR
                   (:statusLote = 'PARA_PRODUZIR' AND h.produzido = false AND h.unidadesVendidas = 0) OR
                   (:statusLote = 'ESTOQUE' AND h.produzido = true AND h.unidadesVendidas < h.unidades) OR
                   (:statusLote = 'VENDIDOS' AND h.unidadesVendidas > 0))
              AND (:excluirLotesPedido = false OR NOT EXISTS (
                    SELECT i.id FROM ItemPedido i WHERE i.loteProducao = h))
            """)
    Page<HistoricoListaResponse> buscarHistoricoFiltrado(
        @Param("nome") String nome,
        @Param("filtrarData") boolean filtrarData,
        @Param("inicio") LocalDateTime inicio,
        @Param("fim") LocalDateTime fim,
        @Param("plataforma") String plataforma,
        @Param("filtrarProduzido") boolean filtrarProduzido,
        @Param("valorProduzido") boolean valorProduzido,
        @Param("filtrarVendido") boolean filtrarVendido,
        @Param("valorVendido") boolean valorVendido,
        @Param("statusLote") String statusLote,
        @Param("excluirLotesPedido") boolean excluirLotesPedido,
        Pageable pageable
    );

    long countByEmbalagem_Id(UUID embalagemId);

    long countByImpressora_Id(UUID impressoraId);

    @Query("""
        SELECT COALESCE(SUM(CASE WHEN c.minutosMaquinaLote > 0 THEN c.minutosMaquinaLote
            ELSE (c.tempoImpressaoMinutos + c.tempoAquecimentoMinutos) * c.fornadas END), 0)
        FROM CalculoHistorico c
        WHERE c.impressora.id = :impressoraId
          AND c.produzido = true
        """)
    Long somarMinutosPorImpressora(@Param("impressoraId") UUID impressoraId);

    long countByPeca_Id(UUID pecaId);

    @Query("""
        SELECT DISTINCT c
        FROM CalculoHistorico c
        LEFT JOIN FETCH c.itensFilamento item
        LEFT JOIN FETCH item.filamento
        WHERE c.id = :id
        """)
    Optional<CalculoHistorico> buscarPorIdComItens(@Param("id") UUID id);

    @Query("""
        SELECT COUNT(DISTINCT h.id)
        FROM CalculoHistorico h
        LEFT JOIN h.itensFilamento item
        WHERE (h.filamento.id = :filamentoId OR item.filamento.id = :filamentoId)
        """)
    long contarUsosDosItensPorFilamento(@Param("filamentoId") UUID filamentoId);

    @Query("""
        SELECT new br.com.criare3d.dto.FilamentoHistoricoUsoResponse(
            h.id,
            h.nomePeca,
            h.dataCalculo,
            COALESCE(SUM(item.quantidadeFilamentoGramas + item.purgaGramas), h.quantidadeFilamentoGramas) * h.unidades,
            COALESCE(item.corFilamento, h.filamento.cor),
            COALESCE(item.codigoCor, h.filamento.codigoCor),
            COALESCE(item.pesoRoloGramas, h.pesoRoloGramas),
            h.vendido
        )
        FROM CalculoHistorico h
        LEFT JOIN h.itensFilamento item ON item.filamento.id = :filamentoId
        WHERE h.produzido = true
          AND (item.id IS NOT NULL OR h.filamento.id = :filamentoId)
        GROUP BY h.id, h.nomePeca, h.dataCalculo, h.vendido, h.unidades, h.quantidadeFilamentoGramas,
                 item.corFilamento, item.codigoCor, item.pesoRoloGramas,
                 h.filamento.cor, h.filamento.codigoCor, h.pesoRoloGramas
        ORDER BY h.dataCalculo DESC
        """)
    List<FilamentoHistoricoUsoResponse> buscarUsosDoFilamento(@Param("filamentoId") UUID filamentoId);

    Optional<CalculoHistorico> findById(UUID id);

    boolean existsById(UUID id);

    @Query("""
        SELECT new br.com.criare3d.dto.AjusteEstoqueCalculoResponse(
            h.id, h.produzido, h.vendido, item.filamento.id,
            (item.quantidadeFilamentoGramas + item.purgaGramas) * h.unidades, h.filamento.id, h.quantidadeFilamentoGramas * h.unidades
        )
        FROM CalculoHistorico h
        LEFT JOIN h.itensFilamento item
        WHERE h.id = :id
        """)
    List<AjusteEstoqueCalculoResponse> buscarDadosParaAtualizarStatus(@Param("id") UUID id);

    @Query("""
        SELECT new br.com.criare3d.dto.AjusteEstoqueCalculoResponse(
            h.id, h.produzido, h.vendido, item.filamento.id,
            (item.quantidadeFilamentoGramas + item.purgaGramas) * h.unidades, h.filamento.id, h.quantidadeFilamentoGramas * h.unidades
        )
        FROM CalculoHistorico h
        LEFT JOIN h.itensFilamento item
        WHERE h.id IN :ids
        """)
    List<AjusteEstoqueCalculoResponse> buscarDadosParaExclusaoEmLote(@Param("ids") Collection<UUID> ids);

    @Modifying
    @Query("""
        UPDATE CalculoHistorico h
        SET h.produzido = :produzido, h.vendido = :vendido
        WHERE h.id = :id
        """)
    int atualizarStatus(@Param("id") UUID id,
                        @Param("produzido") boolean produzido, @Param("vendido") boolean vendido);

    @Modifying
    @Query("""
        UPDATE CalculoHistorico h
        SET h.dataVenda = :dataVenda
        WHERE h.id = :id
        """)
    int atualizarDataVenda(@Param("id") UUID id, @Param("dataVenda") LocalDateTime dataVenda);
}
