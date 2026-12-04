package br.com.criare3d.repository;

import br.com.criare3d.models.PedidoOrcamento;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PedidoOrcamentoRepository extends JpaRepository<PedidoOrcamento, UUID> {
    long countByArquivadoFalseAndStatusIn(Collection<br.com.criare3d.models.enums.StatusPedido> status);

    @org.springframework.data.jpa.repository.Query("select p from PedidoOrcamento p where p.compradorId=:id and p.arquivado=:arquivado and (:status is null or p.status=:status) and (lower(p.titulo) like lower(concat('%',:busca,'%')) or lower(p.cliente) like lower(concat('%',:busca,'%'))) order by p.criadoEm desc")
    org.springframework.data.domain.Page<PedidoOrcamento> buscarDoComprador(@org.springframework.data.repository.query.Param("id") java.util.UUID id, @org.springframework.data.repository.query.Param("arquivado") boolean arquivado, @org.springframework.data.repository.query.Param("busca") String busca, @org.springframework.data.repository.query.Param("status") br.com.criare3d.models.enums.StatusPedido status, org.springframework.data.domain.Pageable pagina);

    @EntityGraph(attributePaths = "itens")
    List<PedidoOrcamento> findByArquivadoFalseAndStatusIn(Collection<br.com.criare3d.models.enums.StatusPedido> status);

    @Query("""
        select distinct p from PedidoOrcamento p left join fetch p.itens
        where p.pagoEm is not null and p.status in (br.com.criare3d.models.enums.StatusPedido.APROVADO,br.com.criare3d.models.enums.StatusPedido.PRONTO)
        and not exists(select v.id from VendaCalculo v where v.pedidoId=p.id and v.unidades>v.unidadesCanceladas)
        """)
    List<PedidoOrcamento> pagosAguardandoVendaLegada();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PedidoOrcamento p WHERE p.id=:id")
    Optional<PedidoOrcamento> bloquear(@Param("id") UUID id);

    @Query("""
        SELECT p FROM PedidoOrcamento p WHERE p.arquivado=:arquivados
        AND (:status IS NULL OR
          (p.status=:status AND (:status<>br.com.criare3d.models.enums.StatusPedido.APROVADO OR EXISTS
            (SELECT i.id FROM ItemPedido i LEFT JOIN i.loteProducao l WHERE i.pedido=p AND i.quantidade>i.usarEstoque AND (l.id IS NULL OR l.produzido IS NULL OR l.produzido=false))))
          OR (:status=br.com.criare3d.models.enums.StatusPedido.PRONTO AND p.status=br.com.criare3d.models.enums.StatusPedido.APROVADO AND NOT EXISTS
            (SELECT i.id FROM ItemPedido i LEFT JOIN i.loteProducao l WHERE i.pedido=p AND i.quantidade>i.usarEstoque AND (l.id IS NULL OR l.produzido IS NULL OR l.produzido=false))))
        AND (:status IS NULL OR :status<>br.com.criare3d.models.enums.StatusPedido.ENTREGUE OR p.pagoEm IS NULL)
        AND (:arquivados=true OR p.status<>br.com.criare3d.models.enums.StatusPedido.ENTREGUE OR p.pagoEm IS NULL)
        AND (lower(p.titulo) LIKE lower(concat('%',:busca,'%')) OR lower(p.cliente) LIKE lower(concat('%',:busca,'%')))
        ORDER BY p.criadoEm DESC
        """)
    Page<PedidoOrcamento> buscar(@Param("busca") String busca, @Param("arquivados") boolean arquivados, @Param("status") br.com.criare3d.models.enums.StatusPedido status, Pageable pagina);

    @Query("""
        SELECT p FROM PedidoOrcamento p WHERE p.arquivado=false AND p.pagoEm IS NOT NULL
        AND p.status=br.com.criare3d.models.enums.StatusPedido.ENTREGUE
        AND (lower(p.titulo) LIKE lower(concat('%',:busca,'%')) OR lower(p.cliente) LIKE lower(concat('%',:busca,'%')))
        ORDER BY p.criadoEm DESC
        """)
    Page<PedidoOrcamento> buscarEntreguesPagos(@Param("busca") String busca, Pageable pagina);

    @Query("""
        SELECT p FROM PedidoOrcamento p WHERE p.arquivado=:arquivados
        AND ((p.status IN (:status) AND (p.status<>br.com.criare3d.models.enums.StatusPedido.APROVADO OR EXISTS
          (SELECT i.id FROM ItemPedido i LEFT JOIN i.loteProducao l WHERE i.pedido=p AND i.quantidade>i.usarEstoque AND (l.id IS NULL OR l.produzido IS NULL OR l.produzido=false))))
          OR (:incluiPronto=true AND p.status=br.com.criare3d.models.enums.StatusPedido.APROVADO AND NOT EXISTS
          (SELECT i.id FROM ItemPedido i LEFT JOIN i.loteProducao l WHERE i.pedido=p AND i.quantidade>i.usarEstoque AND (l.id IS NULL OR l.produzido IS NULL OR l.produzido=false))))
        AND (p.status<>br.com.criare3d.models.enums.StatusPedido.ENTREGUE OR p.pagoEm IS NULL)
        AND (lower(p.titulo) LIKE lower(concat('%',:busca,'%')) OR lower(p.cliente) LIKE lower(concat('%',:busca,'%')))
        ORDER BY p.criadoEm DESC
        """)
    Page<PedidoOrcamento> buscarVarios(@Param("busca") String busca, @Param("arquivados") boolean arquivados,
        @Param("status") java.util.Collection<br.com.criare3d.models.enums.StatusPedido> status,
        @Param("incluiPronto") boolean incluiPronto, Pageable pagina);

    /**
     * Quantos orçamentos cada cliente tem e quando foi o último (cancelados ficam de fora).
     */
    interface ResumoCliente {
        UUID getCompradorId();

        long getTotal();

        long getAbertos();

        java.time.LocalDateTime getUltimo();
    }

    @Query("""
        select p.compradorId as compradorId, count(p) as total, max(p.criadoEm) as ultimo,
        sum(case when p.status in (br.com.criare3d.models.enums.StatusPedido.ENVIADO,
            br.com.criare3d.models.enums.StatusPedido.APROVADO,
            br.com.criare3d.models.enums.StatusPedido.PRONTO) then 1 else 0 end) as abertos
        from PedidoOrcamento p where p.compradorId in :ids and p.arquivado=false
        and p.status<>br.com.criare3d.models.enums.StatusPedido.CANCELADO group by p.compradorId
        """)
    List<ResumoCliente> resumoPorComprador(@Param("ids") Collection<UUID> ids);

    @Query("""
        SELECT p.status, COUNT(p) FROM PedidoOrcamento p
        WHERE p.arquivado=false AND p.criadoEm>=:inicio AND p.criadoEm<:fim
        GROUP BY p.status
        """)
    List<Object[]> contagemPorStatus(@Param("inicio") java.time.LocalDateTime inicio,
                                     @Param("fim") java.time.LocalDateTime fim);

    @Query(value = """
        WITH pedidos_com_valor AS (
          SELECT p.id, COALESCE(p.cliente,'Cliente avulso') AS cliente, p.pago_em,
            COALESCE(SUM(i.preco_unitario*i.quantidade),0) AS subtotal,
            COALESCE(SUM(i.custo+i.taxas_unitarias*i.quantidade),0) AS custo_itens,
            p.desconto, p.desconto_percentual, p.frete, p.custo_frete
          FROM pedido_orcamento p LEFT JOIN item_pedido i ON i.tenant_id=p.tenant_id AND i.pedido_id=p.id
          WHERE p.tenant_id=:tenantId AND NOT p.arquivado AND p.pago_em>=:inicio AND p.pago_em<:fim
            AND p.status IN ('APROVADO','PRONTO','ENTREGUE')
          GROUP BY p.id
        )
        SELECT COUNT(*), COALESCE(SUM(subtotal-CASE WHEN desconto_percentual IS NULL THEN desconto ELSE subtotal*desconto_percentual/100 END+frete),0),
          COALESCE(SUM(subtotal-CASE WHEN desconto_percentual IS NULL THEN desconto ELSE subtotal*desconto_percentual/100 END+frete-custo_itens-custo_frete),0)
        FROM pedidos_com_valor
        """, nativeQuery = true)
    Object[] resumoPedidosPagos(@Param("tenantId") UUID tenantId,
                                @Param("inicio") java.time.LocalDateTime inicio,
                                @Param("fim") java.time.LocalDateTime fim);

    @Query(value = """
        WITH pedidos_com_valor AS (
          SELECT p.id, COALESCE(p.cliente,'Cliente avulso') AS cliente,
            COALESCE(SUM(i.preco_unitario*i.quantidade),0) AS subtotal,
            p.desconto, p.desconto_percentual, p.frete
          FROM pedido_orcamento p LEFT JOIN item_pedido i ON i.tenant_id=p.tenant_id AND i.pedido_id=p.id
          WHERE p.tenant_id=:tenantId AND NOT p.arquivado AND p.pago_em>=:inicio AND p.pago_em<:fim
            AND p.status IN ('APROVADO','PRONTO','ENTREGUE')
          GROUP BY p.id
        )
        SELECT cliente, COALESCE(SUM(subtotal-CASE WHEN desconto_percentual IS NULL THEN desconto ELSE subtotal*desconto_percentual/100 END+frete),0), COUNT(*)
        FROM pedidos_com_valor GROUP BY cliente ORDER BY SUM(subtotal-CASE WHEN desconto_percentual IS NULL THEN desconto ELSE subtotal*desconto_percentual/100 END+frete) DESC
        LIMIT 5
        """, nativeQuery = true)
    List<Object[]> clientesPorVenda(@Param("tenantId") UUID tenantId,
                                    @Param("inicio") java.time.LocalDateTime inicio,
                                    @Param("fim") java.time.LocalDateTime fim);

    @Query(value = """
        WITH em_aberto AS (
          SELECT p.id, COALESCE(SUM(i.preco_unitario*i.quantidade),0) AS subtotal,
            COALESCE(SUM(i.custo+i.taxas_unitarias*i.quantidade),0) AS custos,
            p.desconto, p.desconto_percentual, p.frete, p.previsao
          FROM pedido_orcamento p LEFT JOIN item_pedido i ON i.tenant_id=p.tenant_id AND i.pedido_id=p.id
          WHERE p.tenant_id=:tenantId AND NOT p.arquivado AND p.pago_em IS NULL
            AND p.status IN ('APROVADO','PRONTO','ENTREGUE')
          GROUP BY p.id
        ), valores AS (
          SELECT GREATEST(0, subtotal-CASE WHEN desconto_percentual IS NULL THEN desconto ELSE subtotal*desconto_percentual/100 END+frete) AS total,
            previsao::date AS vencimento FROM em_aberto
        )
        SELECT COALESCE(SUM(total),0),
          COALESCE(SUM(total) FILTER (WHERE vencimento<CURRENT_DATE),0),
          COALESCE(SUM(total) FILTER (WHERE vencimento=CURRENT_DATE),0),
          COALESCE(SUM(total) FILTER (WHERE vencimento>CURRENT_DATE AND vencimento<=CURRENT_DATE+7),0),
          COALESCE(SUM(total) FILTER (WHERE vencimento>CURRENT_DATE+7 AND vencimento<=CURRENT_DATE+30),0)
        FROM valores
        """, nativeQuery = true)
    Object[] receberPorVencimento(@Param("tenantId") UUID tenantId);

    @Query("""
        SELECT p FROM PedidoOrcamento p LEFT JOIN FETCH p.itens
        WHERE p.arquivado=false AND p.status=br.com.criare3d.models.enums.StatusPedido.APROVADO
        ORDER BY p.previsao, p.criadoEm
        """)
    List<br.com.criare3d.models.PedidoOrcamento> filaProducao(org.springframework.data.domain.Pageable pageable);

    @Query("""
        SELECT p FROM PedidoOrcamento p
        WHERE p.arquivado=false AND p.status=br.com.criare3d.models.enums.StatusPedido.ENTREGUE
          AND p.entregueEm>=:inicio AND p.entregueEm<:fim AND p.aprovadoEm IS NOT NULL
        """)
    List<br.com.criare3d.models.PedidoOrcamento> entreguesNoPeriodo(@Param("inicio") java.time.LocalDateTime inicio,
                                                                    @Param("fim") java.time.LocalDateTime fim);
}
