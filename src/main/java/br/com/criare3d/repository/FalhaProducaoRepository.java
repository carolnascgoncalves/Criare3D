package br.com.criare3d.repository;

import br.com.criare3d.models.FalhaProducao;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.time.LocalDateTime;
import java.math.BigDecimal;

public interface FalhaProducaoRepository extends JpaRepository<FalhaProducao, UUID> {
    List<FalhaProducao> findByCalculo_IdOrderByDataRegistroDesc(UUID id);

    boolean existsByCalculo_IdAndCanceladaFalse(UUID id);

    long countByFilamento_Id(UUID id);

    @org.springframework.data.jpa.repository.Query("SELECT DISTINCT f.filamento.id FROM FalhaProducao f WHERE f.filamento.id IN :ids")
    List<UUID> buscarFilamentosComRegistro(@org.springframework.data.repository.query.Param("ids") Collection<UUID> ids);

    @org.springframework.data.jpa.repository.Query("""
        SELECT COALESCE(SUM(f.unidades),0), COALESCE(SUM(f.gramas),0), COALESCE(SUM(f.custoMaterial),0), COALESCE(SUM(f.minutos),0)
        FROM FalhaProducao f WHERE f.cancelada=false AND f.dataRegistro>=:inicio AND f.dataRegistro<:fim
        """)
    Object[] resumirPeriodo(@org.springframework.data.repository.query.Param("inicio") LocalDateTime inicio,
                            @org.springframework.data.repository.query.Param("fim") LocalDateTime fim);
}
