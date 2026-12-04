package br.com.criare3d.service;

import br.com.criare3d.service.interfaces.ConfiguracaoService;
import br.com.criare3d.models.enums.OrdemPagamentoPedido;
import br.com.criare3d.models.CalculoHistorico;
import br.com.criare3d.models.ItemPedido;
import br.com.criare3d.models.PedidoOrcamento;
import br.com.criare3d.models.enums.StatusPedido;
import br.com.criare3d.repository.CalculoHistoricoRepository;
import br.com.criare3d.repository.ImpressoraRepository;
import br.com.criare3d.repository.ItemPedidoRepository;
import br.com.criare3d.repository.PedidoOrcamentoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * Transições do pedido e suas movimentações são uma única transação.
 */
@Service
@Transactional
public class OperacaoPedidoService {
    private final PedidoOrcamentoRepository pedidos;
    private final ItemPedidoRepository itens;
    private final CalculoHistoricoRepository historicos;
    private final ImpressoraRepository impressoras;
    private final CalculoService calculos;
    private final HistoricoCalculoService salvarCalculo;
    private final EntradaPedidoService entradas;
    private final PlanejamentoPedidoService planejamento;
    private final ProducaoService producao;
    private final VendaService vendas;
    private final Clock clock;
    private final FotoPedidoService fotos;
    private final org.springframework.context.ApplicationEventPublisher eventos;
    private final ConfiguracaoService configuracaoService;

    public OperacaoPedidoService(PedidoOrcamentoRepository pedidos, ItemPedidoRepository itens, CalculoHistoricoRepository historicos, ImpressoraRepository impressoras, CalculoService calculos, HistoricoCalculoService salvarCalculo, EntradaPedidoService entradas, PlanejamentoPedidoService planejamento, ProducaoService producao, VendaService vendas, Clock clock, FotoPedidoService fotos, org.springframework.context.ApplicationEventPublisher eventos, ConfiguracaoService configuracaoService) {
        this.eventos=eventos;
        this.fotos = fotos;
        this.pedidos = pedidos;
        this.itens = itens;
        this.historicos = historicos;
        this.impressoras = impressoras;
        this.calculos = calculos;
        this.salvarCalculo = salvarCalculo;
        this.entradas = entradas;
        this.planejamento = planejamento;
        this.producao = producao;
        this.vendas = vendas;
        this.clock = clock;
        this.configuracaoService = configuracaoService;
    }

    public OrdemPagamentoPedido ordemPagamento() {
        return configuracaoService.buscarConfiguracao().map(c -> {
            if (c.getOrdemPagamentoPedido() != null) return c.getOrdemPagamentoPedido();
            return Boolean.TRUE.equals(c.getPagamentoAntesEntrega())
                ? OrdemPagamentoPedido.ANTES_ENTREGA : OrdemPagamentoPedido.APOS_ENTREGA;
        }).orElse(OrdemPagamentoPedido.APOS_ENTREGA);
    }

    public void salvarOrdemPagamento(OrdemPagamentoPedido ordem) {
        configuracaoService.salvarOrdemPagamento(ordem);
    }

    public void aprovar(UUID id, long revisao) {
        var p = bloquear(id, revisao);
        if (p.isArquivado()) throw new IllegalArgumentException("Restaure o orçamento antes de aprovar o pedido.");
        if (p.getStatus() != StatusPedido.ENVIADO)
            throw new IllegalArgumentException("Envie a proposta antes de registrar a aprovação.");
        if (ordemPagamento() == OrdemPagamentoPedido.ANTES_APROVACAO && p.getPagoEm() == null)
            throw new IllegalArgumentException("Registre o pagamento antes de aprovar o pedido.");
        OrcamentoPedidoService.validarProposta(p);
        // Mesma ordem de recursos em pedidos concorrentes; a fila antiga também bloqueia a impressora.
        p.getItens().stream().filter(i -> i.getProduzir() > 0).map(ItemPedido::getImpressoraId).distinct().sorted()
            .forEach(imp -> impressoras.bloquearPorId(imp).orElseThrow(() -> new IllegalArgumentException("Impressora não encontrada.")));
        bloquearLotes(p);
        p.setPrevisao(null);
        for (var i : p.getItens()) {
            if (i.getUsarEstoque() > 0) {
                var h = i.getLoteEstoque();
                if (h == null || !Boolean.TRUE.equals(h.getProduzido()) || i.getUsarEstoque() > h.getUnidades() - (h.getUnidadesVendidas() == null ? 0 : h.getUnidadesVendidas()) - itens.reservadas(h.getId()))
                    throw new IllegalArgumentException("O estoque de " + i.getNome() + " mudou. Volte a proposta para edição e ajuste a quantidade.");
                i.setReservaEstoque(i.getUsarEstoque());
                itens.flush();
            }
            if (i.getProduzir() > 0) {
                var h = calculos.calcularComPrecoFixo(entradas.ler(i, i.getProduzir()), i.getPrecoUnitario());
                BigDecimal custo = h.getCustoTotal().multiply(BigDecimal.valueOf(i.getProduzir()));
                if (i.getUsarEstoque() > 0)
                    custo = custo.add(i.getLoteEstoque().getCustoTotal().multiply(BigDecimal.valueOf(i.getUsarEstoque())));
                if (custo.compareTo(i.getCusto()) != 0)
                    throw new IllegalArgumentException("Os custos de " + i.getNome() + " mudaram. Volte à edição para conferir antes de aprovar.");
                i.setAquecimento(h.getTempoAquecimentoMinutos());
                i.setLoteProducao(salvarCalculo.create(h));
                i.setReservaProducao(i.getProduzir());
                fotos.copiarParaCalculo(i.getId(), i.getLoteProducao().getId());
                planejamento.programar(p, i, h);
            }
        }
        if (p.getPrevisao() == null) p.setPrevisao(LocalDateTime.now(clock));
        p.setAprovadoEm(LocalDateTime.now(clock));
        p.setStatus(pronto(p) ? StatusPedido.PRONTO : StatusPedido.APROVADO);
        if (p.getStatus() == StatusPedido.PRONTO && p.getPagoEm() != null) registrarVendasSeNecessario(p);
        p.setRevisao(p.getRevisao() + 1);
    }

    public void produzir(UUID id, UUID itemId, long revisao) {
        var p = bloquear(id, revisao);
        exigirOperacional(p);
        if (ordemPagamento() == OrdemPagamentoPedido.ANTES_PRODUCAO && p.getPagoEm() == null)
            throw new IllegalArgumentException("Registre o pagamento antes da produção.");
        var i = OrcamentoPedidoService.item(p, itemId);
        if (i.getLoteProducao() == null)
            throw new IllegalArgumentException("Este item será atendido pelo estoque pronto.");
        var resultado = producao.atualizarProduzido(i.getLoteProducao().getId(), true);
        if (resultado != ResultadoOperacao.OK)
            throw new IllegalArgumentException(resultado == ResultadoOperacao.ESTOQUE_INSUFICIENTE ? "Estoque de filamento insuficiente. Registre a compra ou ajuste o saldo antes de produzir." : "Não foi possível registrar a produção.");
        if (i.getPlanejamento() != null) i.getPlanejamento().setConcluido(true);
        p.setStatus(pronto(p) ? StatusPedido.PRONTO : StatusPedido.APROVADO);
        if (p.getStatus() == StatusPedido.PRONTO && p.getPagoEm() != null) registrarVendasSeNecessario(p);
        p.setRevisao(p.getRevisao() + 1);
    }

    public void pagar(UUID id, long revisao) {
        var p = bloquear(id, revisao);
        var ordem = ordemPagamento();
        boolean antecipado = (ordem == OrdemPagamentoPedido.ANTES_APROVACAO && p.getStatus() == StatusPedido.ENVIADO)
            || (ordem == OrdemPagamentoPedido.ANTES_PRODUCAO && p.getStatus() == StatusPedido.APROVADO && !pronto(p));
        if (p.isArquivado()) throw new IllegalArgumentException("Restaure o orçamento antes de registrar o pagamento.");
        if (p.getPagoEm() != null) throw new IllegalArgumentException("O pagamento já foi registrado.");
        if (ordem == OrdemPagamentoPedido.APOS_ENTREGA && p.getStatus() != StatusPedido.ENTREGUE)
            throw new IllegalArgumentException("Registre a entrega antes do pagamento.");
        if (!antecipado) {
            if ((!p.isOperacional() && p.getStatus() != StatusPedido.ENTREGUE) || !pronto(p))
                throw new IllegalArgumentException("Conclua a produção de todas as peças antes do pagamento.");
            registrarVendasSeNecessario(p);
        }
        p.setPagoEm(LocalDateTime.now(clock));
        eventos.publishEvent(new DashboardDadosService.PedidoAlterado(p.getTenantId()));
        p.setRevisao(p.getRevisao() + 1);
    }

    public void entregar(UUID id, long revisao) {
        var p = bloquear(id, revisao);
        exigirOperacional(p);
        bloquearLotes(p);
        if (!pronto(p))
            throw new IllegalArgumentException("Confirme a produção dos itens pendentes antes de entregar.");

        if (ordemPagamento() != OrdemPagamentoPedido.APOS_ENTREGA && p.getPagoEm() == null) {
            throw new IllegalArgumentException("Registre o pagamento antes de entregar (configuração da empresa exige pagamento antes da entrega).");
        }

        registrarVendasSeNecessario(p);
        p.setStatus(StatusPedido.ENTREGUE);
        p.setEntregueEm(LocalDateTime.now(clock));
        eventos.publishEvent(new DashboardDadosService.PedidoAlterado(p.getTenantId()));
        p.setRevisao(p.getRevisao() + 1);
    }

    private void registrarVendasSeNecessario(PedidoOrcamento p) {
        bloquearLotes(p);
        if (vendas.possuiVendaAtivaDoPedido(p.getId())) return;
        if (p.getSubtotal().signum() <= 0) throw new IllegalArgumentException("Confira o valor das peças.");
        for (var i : p.getItens()) {
            i.setReservaEstoque(0);
            i.setReservaProducao(0);
        }
        itens.flush();
        for (var i : p.getItens()) {
            BigDecimal proporcao = i.getPrecoUnitario().divide(p.getSubtotal(), 16, RoundingMode.HALF_UP);
            BigDecimal preco = i.getPrecoUnitario().add(p.getFrete().multiply(proporcao)).setScale(8, RoundingMode.HALF_UP);
            BigDecimal desconto = p.getDesconto().multiply(proporcao).setScale(8, RoundingMode.HALF_UP);
            BigDecimal taxas = i.getTaxasUnitarias().add(p.getCustoFrete().multiply(proporcao)).setScale(8, RoundingMode.HALF_UP);
            if (i.getUsarEstoque() > 0) vender(p, i.getLoteEstoque(), i.getUsarEstoque(), preco, desconto, taxas);
            if (i.getProduzir() > 0) vender(p, i.getLoteProducao(), i.getProduzir(), preco, desconto, taxas);
        }
    }

    private void vender(PedidoOrcamento p, CalculoHistorico h, int q, BigDecimal preco, BigDecimal desconto, BigDecimal taxas) {
        if (vendas.registrarVendaDoPedido(h.getId(), q, preco, desconto, taxas, p.getId()) != ResultadoOperacao.OK)
            throw new IllegalArgumentException("O saldo do lote mudou. Nenhuma entrega foi registrada. Atualize o pedido e confira o estoque.");
    }

    public void cancelar(UUID id, long revisao) {
        var p = bloquear(id, revisao);
        if (p.getStatus() == StatusPedido.CANCELADO)
            throw new IllegalArgumentException("Este pedido já foi cancelado.");
        bloquearLotes(p);
        if (p.getPagoEm() != null || p.getStatus() == StatusPedido.ENTREGUE) vendas.cancelarPedido(id);
        for (var i : p.getItens()) {
            i.setReservaEstoque(0);
            i.setReservaProducao(0);
            if (i.getPlanejamento() != null) {
                i.getPlanejamento().setCancelado(true);
                i.getPlanejamento().setConcluido(false);
            }
        }
        p.setStatus(StatusPedido.CANCELADO);
        p.setCanceladoEm(LocalDateTime.now(clock));
        eventos.publishEvent(new DashboardDadosService.PedidoAlterado(p.getTenantId()));
        p.setRevisao(p.getRevisao() + 1);
    }

    public void recuar(UUID id, long revisao, String destino) {
        var p = bloquear(id, revisao);
        var fases = java.util.List.of("rascunho", "enviado", "produzir", "pronto", "pago", "entregue");
        int atual = switch (p.getStatus()) {
            case ENTREGUE -> 5;
            case PRONTO, APROVADO -> pronto(p) ? (p.getPagoEm() != null ? 4 : 3) : 2;
            case ENVIADO -> 1;
            default -> 0;
        };
        int alvo = fases.indexOf(destino);
        if (p.isArquivado() || alvo < 0 || alvo >= atual || alvo == 4 && p.getPagoEm() == null
            || alvo == 2 && p.getQuantidadeProduzir() == 0 || alvo == 3 && !pronto(p))
            throw new IllegalArgumentException("Escolha uma fase anterior disponível.");
        bloquearLotes(p);
        if (alvo < 4 && (p.getPagoEm() != null || p.getStatus() == StatusPedido.ENTREGUE)) {
            vendas.cancelarPedido(id);
            p.setPagoEm(null);
            for (var i : p.getItens()) {
                i.setReservaEstoque(i.getUsarEstoque());
                i.setReservaProducao(i.getProduzir());
            }
        }
        p.setEntregueEm(null);
        if (alvo <= 2) {
            for (var i : p.getItens()) {
                i.setReservaProducao(0);
                if (alvo < 2) i.setReservaEstoque(0);
            }
            itens.flush();
            for (var i : p.getItens()) {
                if (alvo == 2 && i.getLoteProducao() != null && i.isPronto()
                    && producao.atualizarProduzido(i.getLoteProducao().getId(), false) != ResultadoOperacao.OK)
                    throw new IllegalArgumentException("Não foi possível reabrir a produção deste lote. Confira as vendas e reservas.");
                if (i.getPlanejamento() != null) {
                    i.getPlanejamento().setCancelado(alvo < 2);
                    if (alvo == 2) i.getPlanejamento().setConcluido(false);
                }
                if (alvo < 2) {
                    i.setPlanejamento(null);
                    i.setLoteProducao(null);
                } else i.setReservaProducao(i.getProduzir());
            }
        }
        if (alvo < 2) p.setAprovadoEm(null);
        eventos.publishEvent(new DashboardDadosService.PedidoAlterado(p.getTenantId()));
        if (alvo == 0) p.setEnviadoEm(null);
        p.setStatus(alvo < 2 ? StatusPedido.ENVIADO : alvo == 2 || !pronto(p) ? StatusPedido.APROVADO : StatusPedido.PRONTO);
        p.setRevisao(p.getRevisao() + 1);
    }

    private void bloquearLotes(PedidoOrcamento p) {
        p.getItens().stream()
            .filter(i -> i.getLoteProducao() != null)
            .map(i -> i.getLoteProducao().getId())
            .distinct()
            .sorted()
            .forEach(id -> historicos.bloquearPorId(id).orElseThrow(() -> new IllegalArgumentException("Lote não encontrado.")));
    }

    private PedidoOrcamento bloquear(UUID id, long revisao) {
        var p = pedidos.bloquear(id).orElseThrow(() -> new IllegalArgumentException("Pedido não encontrado."));
        if (p.getRevisao() != revisao)
            throw new IllegalArgumentException("Este pedido foi atualizado em outra aba. Atualize a página antes de continuar.");
        return p;
    }

    private void exigirOperacional(PedidoOrcamento p) {
        if (!p.isOperacional())
            throw new IllegalArgumentException("A operação exige um pedido aprovado e ainda não entregue.");
    }

    private boolean pronto(PedidoOrcamento p) {
        return p.getItens().stream().allMatch(ItemPedido::isPronto);
    }
}
