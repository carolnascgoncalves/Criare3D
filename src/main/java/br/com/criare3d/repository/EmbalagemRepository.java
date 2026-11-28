package br.com.criare3d.repository;

import br.com.criare3d.models.Embalagem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface EmbalagemRepository extends JpaRepository<Embalagem, UUID> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT e FROM Embalagem e WHERE e.id = :id")
    java.util.Optional<Embalagem> bloquearPorId(@org.springframework.data.repository.query.Param("id") UUID id);

    List<Embalagem> findAllByIdIn(Collection<UUID> ids);

    Page<Embalagem> findByNomeContainingIgnoreCase(String nome, Pageable pageable);

    Page<Embalagem> findByArquivadoFalse(Pageable pageable);

    List<Embalagem> findAllByArquivadoFalseOrderByNomeAsc(Pageable pageable);

    Page<Embalagem> findByArquivadoTrue(Pageable pageable);

    Page<Embalagem> findByNomeContainingIgnoreCaseAndArquivadoFalse(String nome, Pageable pageable);

    long countByArquivadoFalse();
}
