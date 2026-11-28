package br.com.criare3d.service;

import br.com.criare3d.models.Embalagem;
import br.com.criare3d.repository.CalculoHistoricoRepository;
import br.com.criare3d.repository.EmbalagemRepository;
import br.com.criare3d.service.interfaces.EmbalagemService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@Transactional
public class EmbalagemServiceImp implements EmbalagemService {

    private final EmbalagemRepository embalagemRepository;
    private final UsuarioLogadoService usuarioLogadoService;
    private final CalculoHistoricoRepository calculoHistoricoRepository;
    private final MovimentacaoService movimentos;

    public EmbalagemServiceImp(EmbalagemRepository embalagemRepository,
                               UsuarioLogadoService usuarioLogadoService,
                               CalculoHistoricoRepository calculoHistoricoRepository,
                               MovimentacaoService movimentos) {
        this.embalagemRepository = embalagemRepository;
        this.usuarioLogadoService = usuarioLogadoService;
        this.calculoHistoricoRepository = calculoHistoricoRepository;
        this.movimentos = movimentos;
    }

    @Override
    public Embalagem create(Embalagem embalagem) {
        validarEstoque(embalagem.getEstoqueUnidades(), embalagem.getEstoqueMinimoUnidades());
        embalagem.setUsuario(usuarioLogadoService.buscarUsuarioAtual());
        Embalagem salva = embalagemRepository.save(embalagem);
        if (salva.getEstoqueUnidades() != null && salva.getEstoqueUnidades() > 0)
            movimentos.registrar("SALDO_INICIAL", salva.getNome(), BigDecimal.valueOf(salva.getEstoqueUnidades()), "un.", "embalagem", salva.getId());
        return salva;
    }

    @Override
    public Optional<Embalagem> update(UUID id, Embalagem patch) {
        return fetchById(id).map(existing -> {
            Integer saldoAntes = existing.getEstoqueUnidades();
            Integer saldoNovo = patch.getEstoqueUnidades() != null ? patch.getEstoqueUnidades() : saldoAntes;
            Integer minimoNovo = patch.getEstoqueMinimoUnidades() != null ? patch.getEstoqueMinimoUnidades() : existing.getEstoqueMinimoUnidades();
            validarEstoque(saldoNovo, minimoNovo);
            if (patch.getNome() != null)
                existing.setNome(patch.getNome());

            if (patch.getCustoUnitario() != null)
                existing.setCustoUnitario(patch.getCustoUnitario());

            if (patch.getEstoqueUnidades() != null) {
                existing.setEstoqueUnidades(patch.getEstoqueUnidades());
                BigDecimal delta = BigDecimal.valueOf(patch.getEstoqueUnidades().longValue() - (saldoAntes == null ? 0 : saldoAntes));
                movimentos.registrar(saldoAntes == null ? "SALDO_INICIAL" : "AJUSTE", existing.getNome(), delta, "un.", "embalagem", id);
            }
            if (patch.getEstoqueMinimoUnidades() != null)
                existing.setEstoqueMinimoUnidades(patch.getEstoqueMinimoUnidades());

            return embalagemRepository.save(existing);
        });
    }

    private static void validarEstoque(Integer estoque, Integer minimo) {
        if (estoque != null && estoque < 0)
            throw new IllegalArgumentException("O saldo da embalagem não pode ser negativo.");
        if (minimo != null && minimo < 0)
            throw new IllegalArgumentException("O estoque mínimo da embalagem não pode ser negativo.");
        if (minimo != null && estoque == null)
            throw new IllegalArgumentException("Informe o estoque atual para configurar o mínimo da embalagem.");
    }

    @Override
    public void delete(UUID id) {
        fetchById(id).ifPresent(embalagemRepository::delete);
    }

    @Override
    public List<UUID> deleteUnused(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        List<UUID> solicitados = ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (solicitados.isEmpty()) return List.of();
        List<UUID> existentes = embalagemRepository.findAllByIdIn(solicitados)
            .stream().map(Embalagem::getId).toList();
        if (existentes.isEmpty()) return List.of();
        Set<UUID> bloqueadas = Set.copyOf(calculoHistoricoRepository.buscarIdsEmbalagemComHistorico(existentes));
        List<UUID> removiveis = existentes.stream().filter(id -> !bloqueadas.contains(id)).toList();
        if (!removiveis.isEmpty()) embalagemRepository.deleteAllByIdInBatch(removiveis);
        return existentes.stream().filter(bloqueadas::contains).toList();
    }

    @Override
    public Page<Embalagem> fetchAll(Pageable pageable) {
        return embalagemRepository.findByArquivadoFalse(pageable);
    }

    @Override
    public long contar() {
        return embalagemRepository.countByArquivadoFalse();
    }

    @Override
    public Optional<Embalagem> fetchById(UUID id) {
        return embalagemRepository.findById(id);
    }

    @Override
    public boolean existsById(UUID id) {
        return embalagemRepository.existsById(id);
    }
}
