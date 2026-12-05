package br.com.criare3d.service;

import br.com.criare3d.repository.EmbalagemRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
@Transactional
public class EmbalagemEstoqueService {
    private final EmbalagemRepository embalagens;
    private final MovimentacaoService movimentos;

    public EmbalagemEstoqueService(EmbalagemRepository embalagens, MovimentacaoService movimentos) {
        this.embalagens = embalagens;
        this.movimentos = movimentos;
    }

    /** An unset balance keeps legacy packaging outside stock control until the user initializes it. */
    public void consumir(UUID id, int unidades, String tipo) {
        consumir(id, unidades, tipo, null);
    }

    public void consumir(UUID id, int unidades, String tipo, UUID operacaoId) {
        if (id == null || unidades <= 0) return;
        var embalagem = embalagens.bloquearPorId(id).orElseThrow(() -> new IllegalArgumentException("Embalagem não encontrada."));
        if (embalagem.getEstoqueUnidades() == null) return;
        if (embalagem.getEstoqueUnidades() < unidades)
            throw new IllegalArgumentException("Estoque insuficiente da embalagem " + embalagem.getNome() + ". Atualize o saldo antes de concluir a venda.");
        int saldo = embalagem.getEstoqueUnidades() - unidades;
        embalagem.setEstoqueUnidades(saldo);
        movimentos.registrar(tipo, embalagem.getNome(), BigDecimal.valueOf(-unidades), "un.", "embalagem", id, null, BigDecimal.valueOf(saldo), operacaoId);
    }

    public void devolver(UUID id, int unidades, String tipo) {
        devolver(id, unidades, tipo, null);
    }

    public void devolver(UUID id, int unidades, String tipo, UUID operacaoId) {
        if (id == null || unidades <= 0) return;
        var embalagem = embalagens.bloquearPorId(id).orElseThrow(() -> new IllegalArgumentException("Embalagem não encontrada."));
        if (embalagem.getEstoqueUnidades() == null) return;
        int saldo = Math.addExact(embalagem.getEstoqueUnidades(), unidades);
        embalagem.setEstoqueUnidades(saldo);
        movimentos.registrar(tipo, embalagem.getNome(), BigDecimal.valueOf(unidades), "un.", "embalagem", id, null, BigDecimal.valueOf(saldo), operacaoId);
    }
}
