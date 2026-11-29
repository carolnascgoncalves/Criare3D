package br.com.criare3d.service;

import br.com.criare3d.models.Filamento;
import br.com.criare3d.models.PedidoOrcamento;
import br.com.criare3d.repository.PedidoOrcamentoRepository;
import br.com.criare3d.repository.CalculoHistoricoRepository;
import br.com.criare3d.service.interfaces.EmbalagemService;
import br.com.criare3d.service.interfaces.FilamentoService;
import br.com.criare3d.service.interfaces.ImpressoraService;
import br.com.criare3d.service.interfaces.PecaService;
import org.springframework.ui.Model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@org.springframework.stereotype.Service
public class DashboardDadosService {

    @org.springframework.beans.factory.annotation.Autowired
    private br.com.criare3d.repository.VendaProdutoLojaRepository outrasVendas;

    public void invalidar(UUID tenant) {
        cache.asMap().keySet().removeIf(chave -> chave.tenant().equals(tenant));
    }

    @org.springframework.beans.factory.annotation.Autowired
    private PedidoOrcamentoRepository pedidos;

    @org.springframework.beans.factory.annotation.Autowired
    private br.com.criare3d.repository.CompradorRepository compradores;

    @org.springframework.beans.factory.annotation.Autowired
    private br.com.criare3d.repository.FalhaProducaoRepository falhas;

    public record PedidoAlterado(UUID tenant) {}
    @org.springframework.transaction.event.TransactionalEventListener
    public void atualizarDepoisDoPedido(PedidoAlterado evento) {
        invalidar(evento.tenant());
    }

    private BigDecimal lucroLegado(List<PedidoOrcamento> pagos, LocalDateTime inicio, LocalDateTime fim) {
        return pagos.stream().filter(p -> !p.getPagoEm().isBefore(inicio) && p.getPagoEm().isBefore(fim))
            .map(PedidoOrcamento::getLucro).reduce(ZERO, BigDecimal::add);
    }

    private record Outros(long unidades, BigDecimal receita, BigDecimal lucro, long semCusto) {
    }

    private Outros outros(LocalDateTime inicio, LocalDateTime fim) {
        var r = outrasVendas == null ? null : outrasVendas.resumir(inicio, fim);
        return r == null ? new Outros(0, ZERO, ZERO, 0) : new Outros(numero(r.getUnidades()), valor(r.getReceita()), valor(r.getLucro()), numero(r.getSemCusto()));
    }

    private BigDecimal lucroEntre(List<PedidoOrcamento> pagos, LocalDateTime inicio, LocalDateTime fim) {
        return valor(historicoRepository.somarLucroVendidoEntre(inicio, fim)).add(outros(inicio, fim).lucro()).add(lucroLegado(pagos,inicio,fim));
    }

    private List<Object[]> dias(LocalDateTime inicio, LocalDateTime fim) {
        var linhas = new ArrayList<Object[]>(historicoRepository.somarLucroVendidoPorDia(inicio, fim));
        if (outrasVendas != null) linhas.addAll(outrasVendas.lucroPorDia(inicio, fim));
        return linhas;
    }

    private List<Object[]> meses(LocalDateTime inicio, LocalDateTime fim) {
        var linhas = new ArrayList<Object[]>(historicoRepository.somarLucroVendidoPorMes(inicio, fim));
        if (outrasVendas != null) linhas.addAll(outrasVendas.lucroPorMes(inicio, fim));
        return linhas;
    }

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private final CalculoHistoricoRepository historicoRepository;
    private final DashboardService dashboardService;
    private final UsuarioLogadoService usuarioLogadoService;
    private final PecaService pecaService;
    private final FilamentoService filamentoService;
    private final ImpressoraService impressoraService;
    private final EmbalagemService embalagemService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DashboardSnapshotService snapshots;

    public DashboardDadosService(
        CalculoHistoricoRepository historicoRepository,
        DashboardService dashboardService,
        UsuarioLogadoService usuarioLogadoService,
        PecaService pecaService,
        FilamentoService filamentoService,
        ImpressoraService impressoraService,
        EmbalagemService embalagemService) {
        this.historicoRepository = historicoRepository;
        this.dashboardService = dashboardService;
        this.usuarioLogadoService = usuarioLogadoService;
        this.pecaService = pecaService;
        this.filamentoService = filamentoService;
        this.impressoraService = impressoraService;
        this.embalagemService = embalagemService;
    }

    private final com.github.benmanes.caffeine.cache.Cache<Chave, Map<String, Object>> cache =
        com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
            .expireAfterWrite(java.time.Duration.ofSeconds(30)).maximumSize(500).build();

    public Map<String, Object> buscar(String periodo) {
        String selecionado = List.of("7", "30", "90", "tudo").contains(periodo) ? periodo : "30";
        UUID tenant = usuarioLogadoService.buscarTenantIdAtual();
        if (tenant == null) throw new IllegalStateException("Conta sem organização.");
        LocalDate hoje = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        return cache.get(new Chave(tenant, selecionado, hoje), chave -> carregar(chave.periodo(), chave.hoje(), chave.tenant()));
    }

    private record Chave(UUID tenant, String periodo, LocalDate hoje) {
    }

    private Map<String, Object> carregar(String periodo, LocalDate hoje, UUID tenant) {
        Model model = new org.springframework.ui.ExtendedModelMap();
        if (!List.of("7", "30", "90", "tudo").contains(periodo)) {
            periodo = "30";
        }

        LocalDateTime inicio = switch (periodo) {
            case "7" -> hoje.minusDays(6).atStartOfDay();
            case "90" -> hoje.minusDays(89).atStartOfDay();
            case "tudo" -> LocalDateTime.of(1900, 1, 1, 0, 0);
            default -> hoje.minusDays(29).atStartOfDay();
        };
        LocalDateTime fim = hoje.plusDays(1).atStartOfDay();

        var resumo = dashboardService.resumir(tenant, inicio, fim);
        long calculos = resumo.calculadas();
        long produzidos = resumo.produzidas();
        long vendidos = resumo.vendidas();
        var pagos = pedidos == null ? List.<PedidoOrcamento>of() : pedidos.pagosAguardandoVendaLegada();
        BigDecimal lucroVendido = resumo.lucroVendido().add(lucroLegado(pagos,inicio,fim));
        long minutosVendidos = resumo.minutosVendidos();
        long minutosProduzidos = resumo.minutosProduzidos();
        BigDecimal gramasUsadas = resumo.gramasFilamento();
        BigDecimal lucroPorHora = minutosVendidos <= 0
            ? ZERO
            : lucroVendido.multiply(BigDecimal.valueOf(60))
            .divide(BigDecimal.valueOf(minutosVendidos), 2, RoundingMode.HALF_UP);

        var outros = outros(inicio, fim);
        model.addAttribute("lucroImpressao3d", lucroVendido);
        model.addAttribute("unidadesOutrosProdutos", outros.unidades());
        model.addAttribute("receitaOutrosProdutos", outros.receita());
        model.addAttribute("lucroOutrosProdutos", outros.lucro());
        model.addAttribute("unidadesOutrosSemCusto", outros.semCusto());
        model.addAttribute("totalVendasLoja", vendidos + outros.unidades());
        lucroVendido = lucroVendido.add(outros.lucro());
        // O fluxo acompanha um único grupo de cálculos, sem misturar datas de produção e venda.
        var fluxo = historicoRepository.resumirFluxoProducao(inicio, fim);
        long fluxoCalculados = fluxo == null ? 0 : numero(fluxo.getCalculadas());
        long fluxoProduzidos = fluxo == null ? 0 : numero(fluxo.getProduzidas());
        long fluxoVendidos = fluxo == null ? 0 : numero(fluxo.getVendidas());
        model.addAttribute("fluxoCalculados", fluxoCalculados);
        model.addAttribute("fluxoProduzidos", fluxoProduzidos);
        model.addAttribute("fluxoVendidos", fluxoVendidos);
        model.addAttribute("fluxoPercentualProduzido", percentual(fluxoProduzidos, fluxoCalculados));
        model.addAttribute("fluxoPercentualVendido", percentual(fluxoVendidos, fluxoProduzidos));
        model.addAttribute("fluxoAguardandoVenda", Math.max(0, fluxoProduzidos - fluxoVendidos));
        var ritmoProducao = historicoRepository.somarProducaoPorDia(
            tenant, inicio, fim).stream()
            .map(linha -> Map.<String, Object>of("data", linha[0].toString(), "unidades", numero(linha[1])))
            .toList();
        model.addAttribute("ritmoProducao", ritmoProducao);
        model.addAttribute("periodo", periodo);
        model.addAttribute("totalCalculos", calculos);
        model.addAttribute("totalProduzidos", produzidos);
        model.addAttribute("totalVendidos", vendidos);
        model.addAttribute("aguardandoVenda", Math.max(0, produzidos - vendidos));
        model.addAttribute("percentualProduzido", percentual(produzidos, calculos));
        model.addAttribute("percentualVendido", percentual(vendidos, calculos));
        model.addAttribute("percentualVendidoProduzido", percentual(vendidos, produzidos));
        model.addAttribute("lucroVendido", lucroVendido);
        model.addAttribute("lucroPorHora", lucroPorHora);
        model.addAttribute("horasProduzidas", BigDecimal.valueOf(minutosProduzidos)
            .divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP));
        model.addAttribute("filamentoUsadoKg", gramasUsadas
            .divide(BigDecimal.valueOf(1000), 2, RoundingMode.HALF_UP));

        List<Map<String, Object>> plataformas = montarPlataformas(
            historicoRepository.somarLucroPorPlataformaDesde(inicio));
        model.addAttribute("lucrosPorPlataforma", plataformas);
        BigDecimal lucroPlataformas = plataformas.stream()
            .map(item -> (BigDecimal) item.get("lucro"))
            .reduce(ZERO, BigDecimal::add);
        long vendasPlataformas = plataformas.stream()
            .mapToLong(item -> (long) item.get("vendas")).sum();
        model.addAttribute("lucroPlataformas", lucroPlataformas);
        model.addAttribute("vendasPlataformas", vendasPlataformas);
        model.addAttribute("lucroPlataformaNomes", plataformas.stream().map(item -> item.get("nome")).toList());
        model.addAttribute("lucroPlataformaValores", plataformas.stream().map(item -> item.get("lucro")).toList());
        model.addAttribute("lucroPlataformaCores", plataformas.stream().map(item -> item.get("cor")).toList());
        List<Object[]> linhasCategorias = historicoRepository.somarVendasPorCategoria(
            tenant, inicio, fim);
        List<Map<String, Object>> vendasCategorias = montarVendasPorCategoria(linhasCategorias);
        if (outros.unidades() > 0) {
            var categoria = new LinkedHashMap<String, Object>();
            categoria.put("nome", "Outros produtos (não 3D)");
            categoria.put("unidades", outros.unidades());
            categoria.put("lucro", outros.lucro());
            vendasCategorias.add(categoria);
        }
        model.addAttribute("vendasCategorias", vendasCategorias);
        model.addAttribute("vendasCategoriaNomes", vendasCategorias.stream().map(item -> item.get("nome")).toList());
        model.addAttribute("vendasCategoriaUnidades", vendasCategorias.stream().map(item -> item.get("unidades")).toList());
        model.addAttribute("vendasCategoriaLucros", vendasCategorias.stream().map(item -> item.get("lucro")).toList());
        adicionarSerieLucro(pagos,model, periodo, hoje, inicio, fim, lucroVendido);
        List<Map<String, Object>> composicao = montarComposicao(
            historicoRepository.somarComposicaoCustosProduzidosEntre(inicio, fim));
        model.addAttribute("composicaoCustos", composicao);
        model.addAttribute("totalCustos", composicao.stream()
            .map(item -> (BigDecimal) item.get("valor"))
            .reduce(ZERO, BigDecimal::add));
        List<Object[]> totaisPorImpressora = historicoRepository.somarHorasPorImpressoraDesde(inicio);
        model.addAttribute("horasPorImpressora", montarImpressoras(totaisPorImpressora));

        List<Map<String, Object>> estoque = montarEstoque(6);
        model.addAttribute("estoqueFilamentos", estoque);
        model.addAttribute("totalPecas", pecaService.contar());
        model.addAttribute("totalFilamentos", filamentoService.contar());
        long totalImpressoras = impressoraService.contar();
        model.addAttribute("totalImpressoras", totalImpressoras);
        model.addAttribute("totalEmbalagens", embalagemService.contar());
        model.addAttribute("impressorasSemProducao", Math.max(0, totalImpressoras - totaisPorImpressora.size()));
        model.addAttribute("calculosRecentes", historicoRepository.buscarCalculosRecentes(
            org.springframework.data.domain.PageRequest.of(0, 5)));
        model.addAttribute("widgets", montarWidgets(periodo, hoje, inicio, fim, tenant, lucroVendido, pagos,
            produzidos, minutosVendidos, vendasPlataformas, composicao, totaisPorImpressora, estoque, ritmoProducao));

        return java.util.Collections.unmodifiableMap(new LinkedHashMap<>(model.asMap()));
    }

    private Map<String, Object> montarWidgets(String periodo, LocalDate hoje, LocalDateTime inicio, LocalDateTime fim,
            UUID tenant, BigDecimal lucro, List<PedidoOrcamento> pagos, long produzidos, long minutosVendidos, long vendasPlataformas,
            List<Map<String, Object>> custos, List<Object[]> horasImpressoras,
            List<Map<String, Object>> estoque, List<Map<String, Object>> ritmo) {
        Map<String, Object> widgets = new LinkedHashMap<>();
        Object[] vendas = preencherColunas(historicoRepository.resumoVendasParaWidgets(tenant, inicio, fim), 0L, ZERO, ZERO, ZERO);
        Object[] pedidosPagos = preencherColunas(pedidos.resumoPedidosPagos(tenant, inicio, fim), 0L, ZERO, ZERO);
        var outrosVendas = outrasVendas == null ? null : outrasVendas.resumir(inicio, fim);
        long qtdVendas = numero(vendas[0]) + numero(pedidosPagos[0])
            + (outrasVendas == null ? 0 : outrasVendas.contarVendasNoPeriodo(inicio, fim));
        BigDecimal receita = valor(vendas[1]).add(valor(pedidosPagos[1])).add(outrosVendas == null ? ZERO : valor(outrosVendas.getReceita()));
        BigDecimal lucroTotal = valor(vendas[2]).add(valor(pedidosPagos[2])).add(outrosVendas == null ? ZERO : valor(outrosVendas.getLucro()));
        BigDecimal margemTotal = receita.signum() == 0 ? ZERO : lucroTotal.multiply(BigDecimal.valueOf(100)).divide(receita, 1, RoundingMode.HALF_UP);
        widgets.put("resumo-lucro", Map.of("revenue", receita, "cost", receita.subtract(lucroTotal), "margin", margemTotal));
        BigDecimal ticket = qtdVendas == 0 ? ZERO : receita.divide(BigDecimal.valueOf(qtdVendas), 2, RoundingMode.HALF_UP);
        BigDecimal margem = receita.signum() == 0 ? ZERO : lucroTotal.multiply(BigDecimal.valueOf(100)).divide(receita, 1, RoundingMode.HALF_UP);
        BigDecimal ticketAnterior = null;
        BigDecimal margemAnterior = null;
        BigDecimal lucroHoraAnterior = null;
        BigDecimal energiaAnterior = null;
        BigDecimal prazoAnterior = null;
        BigDecimal falhaAnterior = null;
        List<PedidoOrcamento> entregasAtuais = pedidos.entreguesNoPeriodo(inicio, fim);
        if (!periodo.equals("tudo")) {
            long diasPeriodo = Math.max(1, java.time.temporal.ChronoUnit.DAYS.between(inicio.toLocalDate(), fim.toLocalDate()));
            LocalDateTime inicioAnterior = inicio.minusDays(diasPeriodo);
            LocalDateTime fimAnterior = inicio;
            Object[] vendasAnteriores = preencherColunas(historicoRepository.resumoVendasParaWidgets(tenant, inicioAnterior, fimAnterior), 0L, ZERO, ZERO, ZERO);
            Object[] pedidosAnteriores = preencherColunas(pedidos.resumoPedidosPagos(tenant, inicioAnterior, fimAnterior), 0L, ZERO, ZERO);
            var outrasAnteriores = outrasVendas == null ? null : outrasVendas.resumir(inicioAnterior, fimAnterior);
            long quantidadeAnterior = numero(vendasAnteriores[0]) + numero(pedidosAnteriores[0])
                + (outrasVendas == null ? 0 : outrasVendas.contarVendasNoPeriodo(inicioAnterior, fimAnterior));
            BigDecimal receitaAnterior = valor(vendasAnteriores[1]).add(valor(pedidosAnteriores[1]))
                .add(outrasAnteriores == null ? ZERO : valor(outrasAnteriores.getReceita()));
            BigDecimal lucroAnterior = valor(vendasAnteriores[2]).add(valor(pedidosAnteriores[2]))
                .add(outrasAnteriores == null ? ZERO : valor(outrasAnteriores.getLucro()));
            if (quantidadeAnterior > 0) ticketAnterior = receitaAnterior.divide(BigDecimal.valueOf(quantidadeAnterior), 2, RoundingMode.HALF_UP);
            if (receitaAnterior.signum() != 0) margemAnterior = lucroAnterior.multiply(BigDecimal.valueOf(100)).divide(receitaAnterior, 1, RoundingMode.HALF_UP);
            var resumoAnterior = dashboardService.resumir(tenant, inicioAnterior, fimAnterior);
            long minutosAnteriores = resumoAnterior.minutosVendidos();
            if (minutosAnteriores > 0) lucroHoraAnterior = lucroEntre(pagos, inicioAnterior, fimAnterior).multiply(BigDecimal.valueOf(60)).divide(BigDecimal.valueOf(minutosAnteriores), 2, RoundingMode.HALF_UP);
            var custosAnteriores = montarComposicao(historicoRepository.somarComposicaoCustosProduzidosEntre(inicioAnterior, fimAnterior));
            energiaAnterior = custosAnteriores.stream().filter(c -> "Energia".equals(c.get("nome")))
                .findFirst().map(c -> valor(c.get("valor"))).orElse(ZERO);
            var entregasAnteriores = pedidos.entreguesNoPeriodo(inicioAnterior, fimAnterior);
            if (!entregasAtuais.isEmpty() && !entregasAnteriores.isEmpty()) prazoAnterior = deliveryAverageDays(entregasAnteriores);
            Object[] falhaPeriodoAnterior = preencherColunas(falhas.resumirPeriodo(inicioAnterior, fimAnterior), 0L, ZERO, ZERO);
            long produzidosAnterior = resumoAnterior.produzidas();
            if (produzidosAnterior > 0) {
                falhaAnterior = BigDecimal.valueOf(numero(falhaPeriodoAnterior[0]) * 100.0 / produzidosAnterior)
                    .setScale(1, RoundingMode.HALF_UP);
            }
        }
        widgets.put("ticket-medio", metric(ticket, "por venda", "R$", ticketAnterior));
        widgets.put("margem-media", metric(margem, "margem no período", "%", margemAnterior));
        BigDecimal lucroHora = minutosVendidos == 0 ? ZERO : lucro.multiply(BigDecimal.valueOf(60)).divide(BigDecimal.valueOf(minutosVendidos), 2, RoundingMode.HALF_UP);
        widgets.put("lucro-hora", metric(lucroHora, "por hora de impressão", "R$", lucroHoraAnterior));
        BigDecimal pedidosAbertos = BigDecimal.valueOf(pedidos.countByArquivadoFalseAndStatusIn(List.of(
            br.com.criare3d.models.enums.StatusPedido.ENVIADO, br.com.criare3d.models.enums.StatusPedido.APROVADO,
            br.com.criare3d.models.enums.StatusPedido.PRONTO)));
        BigDecimal pecasEstoque = BigDecimal.valueOf(historicoRepository.contarUnidadesEmEstoque());
        DashboardSnapshotService.Snapshot snapshotAnterior = snapshots == null || periodo.equals("tudo") ? null
            : snapshots.anterior(tenant, hoje.minusDays(days(periodo))).orElse(null);
        widgets.put("pedidos-abertos", metric(pedidosAbertos, "orçamentos enviados e pedidos em andamento", "n",
            snapshotAnterior == null ? null : BigDecimal.valueOf(snapshotAnterior.pedidosAbertos())));
        widgets.put("pecas-estoque", metric(pecasEstoque, "peças prontas", "n",
            snapshotAnterior == null ? null : BigDecimal.valueOf(snapshotAnterior.pecasEstoque())));
        var energia = custos.stream().filter(c -> "Energia".equals(c.get("nome"))).findFirst();
        widgets.put("custo-energia", metric(energia.map(c -> valor(c.get("valor"))).orElse(ZERO), "custo de energia produzido", "R$", energiaAnterior));

        widgets.put("top-pecas-vendidas", rows(historicoRepository.topPecasVendidas(inicio, fim, org.springframework.data.domain.PageRequest.of(0, 5)), 1, 1, "unidades"));
        widgets.put("top-pecas-lucrativas", rows(historicoRepository.topPecasLucrativas(inicio, fim, org.springframework.data.domain.PageRequest.of(0, 5)), 2, 2, "R$"));
        widgets.put("top-clientes", rows(pedidos.clientesPorVenda(tenant, inicio, fim), 1, 1, "R$"));
        widgets.put("clientes-inativos", customerRows(compradores.clientesSemCompra(tenant, hoje.minusDays(30).atStartOfDay()), hoje));
        widgets.put("vendas-mensais", monthlyRows(historicoRepository.vendasPorMes(inicio, fim)));
        widgets.put("taxas-plataforma", rows(historicoRepository.taxasPorPlataforma(inicio, fim), 1, 1, "R$"));
        widgets.put("funil-orcamentos", orderStatusRows(pedidos.contagemPorStatus(inicio, fim)));
        widgets.put("prazo-entrega", deliveryMetric(entregasAtuais, prazoAnterior));

        widgets.put("utilizacao-impressoras", printerRows(horasImpressoras, periodo.equals("tudo") ? 365 : days(periodo)));
        Object[] falha = preencherColunas(falhas.resumirPeriodo(inicio, fim), 0L, ZERO, ZERO);
        long unidadesFalha = numero(falha[0]);
        BigDecimal gramasFalha = valor(falha[1]);
        BigDecimal custoFalha = valor(falha[2]);
        widgets.put("falhas-desperdicio", failureMetric(unidadesFalha, produzidos, gramasFalha, custoFalha, falhaAnterior));
        widgets.put("pecas-paradas", stalledRows(historicoRepository.pecasParadas(org.springframework.data.domain.PageRequest.of(0, 5)), hoje));
        widgets.put("fila-producao", queueRows(pedidos.filaProducao(org.springframework.data.domain.PageRequest.of(0, 6))));
        List<Object[]> consumo = historicoRepository.consumoFilamentoPorCor(inicio, fim);
        widgets.put("consumo-filamento", consumoRows(consumo));
        widgets.put("previsao-estoque", forecastRows(montarEstoque(1000), consumo, periodo.equals("tudo") ? 365 : days(periodo)));
        widgets.put("filamentos-minimo", lowStockRows(montarEstoque(1000)));
        List<br.com.criare3d.models.Embalagem> embalagens = embalagemService.fetchAll(org.springframework.data.domain.PageRequest.of(0, 1000)).getContent();
        widgets.put("embalagens-acabando", packagingLowRows(embalagens));
        widgets.put("itens-repor", packagingReplenishmentRows(embalagens));
        widgets.put("composicao-custos", costRows(custos));
        widgets.put("receber-vencimento", receivingRows(pedidos.receberPorVencimento(tenant)));
        return widgets;
    }

    private static int days(String periodo) {
        return switch (periodo) {
            case "7" -> 7;
            case "90" -> 90;
            default -> 30;
        };
    }

    private static Map<String, Object> metric(BigDecimal value, String detail, String kind) {
        return Map.of("value", value, "detail", detail, "kind", kind);
    }
    private static Object[] preencherColunas(Object[] row, Object... defaults) {
        if (row == null) return defaults;
        if (row.length >= defaults.length) return row;
        Object[] padded = Arrays.copyOf(row, defaults.length);
        System.arraycopy(defaults, row.length, padded, row.length, defaults.length - row.length);
        return padded;
    }
    private static Map<String, Object> metric(BigDecimal value, String detail, String kind, BigDecimal previous) {
        Map<String, Object> result = new LinkedHashMap<>(metric(value, detail, kind));
        if (previous != null) {
            result.put("previous", previous);
            if (kind.equals("%")) {
                result.put("change", value.subtract(previous).setScale(1, RoundingMode.HALF_UP).doubleValue());
            } else if (kind.equals("n")) {
                result.put("change", value.subtract(previous).setScale(0, RoundingMode.HALF_UP).doubleValue());
            } else if (previous.signum() != 0) {
                result.put("change", value.subtract(previous).multiply(BigDecimal.valueOf(100))
                    .divide(previous.abs(), 0, RoundingMode.HALF_UP).intValue());
            }
        }
        return result;
    }
    private static List<Map<String, Object>> rows(List<Object[]> source, int valueIndex, int amountIndex, String kind) {
        return source.stream().map(row -> Map.<String, Object>of(
            "label", Objects.toString(row[0], "Sem nome"),
            "amount", amountIndex < row.length ? valor(row[amountIndex]) : ZERO,
            "value", Objects.toString(valueIndex < row.length ? row[valueIndex] : "0", "0"),
            "kind", kind
        )).toList();
    }
    private static List<Map<String, Object>> customerRows(List<Object[]> source, LocalDate hoje) {
        return source.stream().map(row -> {
            Object last = row[1];
            LocalDate lastDate = last instanceof java.sql.Timestamp ts ? ts.toLocalDateTime().toLocalDate()
                : last instanceof LocalDateTime dateTime ? dateTime.toLocalDate()
                : last instanceof LocalDate date ? date : null;
            String detail = lastDate == null ? "Nunca comprou"
                : java.time.temporal.ChronoUnit.DAYS.between(lastDate, hoje) + " dias sem comprar";
            return Map.<String, Object>of(
                "label", Objects.toString(row[0], "Cliente"),
                "value", "—",
                "amount", 0,
                "detail", detail
            );
        }).toList();
    }
    private static List<Map<String, Object>> monthlyRows(List<Object[]> source) {
        List<Map<String, Object>> result = new ArrayList<>();
        BigDecimal previous = ZERO;
        for (int i = 0; i < source.size(); i++) {
            Object[] row = source.get(i);
            BigDecimal amount = valor(row[3]);
            int change = i == 0 || previous.signum() == 0 ? 0
                : amount.subtract(previous).multiply(BigDecimal.valueOf(100))
                    .divide(previous, 0, RoundingMode.HALF_UP).intValue();
            result.add(Map.of(
                "label", String.format(Locale.ROOT, "%02d/%04d", numero(row[1]), numero(row[0])),
                "value", amount,
                "amount", amount,
                "kind", "R$",
                "detail", numero(row[2]) + " vendas",
                "change", change
            ));
            previous = amount;
        }
        return result;
    }
    private static List<Map<String, Object>> orderStatusRows(List<Object[]> source) {
        Map<String, Long> counts = new HashMap<>();
        source.forEach(row -> counts.put(Objects.toString(row[0]), numero(row[1])));
        long enviados = counts.getOrDefault("ENVIADO", 0L);
        long aprovados = counts.getOrDefault("APROVADO", 0L) + counts.getOrDefault("PRONTO", 0L);
        long entregues = counts.getOrDefault("ENTREGUE", 0L);
        return List.of(row("Enviados", enviados), row("Aprovados", aprovados), row("Entregues", entregues));
    }
    private static Map<String, Object> row(String label, long value) {
        return Map.of("label", label, "value", String.valueOf(value), "amount", value);
    }

    private static BigDecimal deliveryAverageDays(List<PedidoOrcamento> orders) {
        double averageDays = orders.stream()
            .filter(order -> order.getAprovadoEm() != null && order.getEntregueEm() != null)
            .mapToLong(order -> java.time.Duration.between(order.getAprovadoEm(), order.getEntregueEm()).toHours())
            .average()
            .orElse(0) / 24.0;
        return BigDecimal.valueOf(averageDays).setScale(1, RoundingMode.HALF_UP);
    }
    private static Map<String, Object> deliveryMetric(List<PedidoOrcamento> orders, BigDecimal previous) {
        return metric(deliveryAverageDays(orders), "dias entre aprovação e entrega", "dias", previous);
    }

    private static List<Map<String, Object>> printerRows(List<Object[]> source, int periodDays) {
        double capacityHours = Math.max(1, periodDays * 24.0);
        return source.stream().map(row -> {
            double usedHours = numero(row[1]) / 60.0;
            double utilization = Math.min(100, usedHours / capacityHours * 100);
            return Map.<String, Object>of(
                "label", Objects.toString(row[0], "Impressora"),
                "value", String.format(Locale.ROOT, "%.0f%%", utilization),
                "amount", utilization,
                "detail", String.format(Locale.ROOT, "%.1f de %.0f h", usedHours, capacityHours)
            );
        }).toList();
    }
    private static Map<String, Object> failureMetric(long units, long produced, BigDecimal grams, BigDecimal cost, BigDecimal previous) {
        BigDecimal rate = produced == 0 ? ZERO : BigDecimal.valueOf(units * 100.0 / produced).setScale(1, RoundingMode.HALF_UP);
        return metric(rate, units + " unidades perdidas · " + formatNumber(grams) + " g · R$ " + formatNumber(cost), "%", previous);
    }
    private static List<Map<String, Object>> stalledRows(List<Object[]> source, LocalDate hoje) {
        return source.stream().map(row -> {
            Object date = row[2];
            LocalDate produced = date instanceof java.sql.Timestamp timestamp ? timestamp.toLocalDateTime().toLocalDate()
                : date instanceof LocalDateTime dateTime ? dateTime.toLocalDate()
                : date instanceof LocalDate localDate ? localDate : null;
            long daysWithoutSale = produced == null ? 0 : java.time.temporal.ChronoUnit.DAYS.between(produced, hoje);
            return Map.<String, Object>of(
                "label", Objects.toString(row[0], "Peça"),
                "value", daysWithoutSale + " dias",
                "amount", numero(row[1]),
                "detail", numero(row[1]) + " unidades sem venda"
            );
        }).toList();
    }
    private static List<Map<String, Object>> queueRows(List<PedidoOrcamento> source) {
        return source.stream()
            .flatMap(order -> order.getItens().stream()
                .filter(item -> item.getProduzir() > 0)
                .map(item -> Map.<String, Object>of(
                    "label", Objects.toString(order.getCliente(), order.getTitulo())
                        + " · " + item.getProduzir() + " " + item.getNome(),
                    "value", order.getPrevisao() == null ? "Sem prazo" : order.getPrevisao().toLocalDate().toString(),
                    "amount", item.getProduzir()
                )))
            .limit(6)
            .toList();
    }
    private static List<Map<String, Object>> forecastRows(List<Map<String, Object>> stocks, List<Object[]> consumption, int periodDays) {
        return stocks.stream().map(stock -> {
            String label = Objects.toString(stock.get("nome"), "");
            double usedGrams = consumption.stream()
                .filter(row -> Objects.toString(row[0], "").equalsIgnoreCase(label))
                .mapToDouble(row -> valor(row[1]).doubleValue())
                .sum();
            double dailyGrams = usedGrams / Math.max(periodDays, 1);
            double remainingGrams = valor(stock.get("gramas")).doubleValue();
            String estimate = dailyGrams > 0
                ? String.format(Locale.ROOT, "~%.0f dias", remainingGrams / dailyGrams)
                : "Sem consumo recente";
            return Map.<String, Object>of(
                "label", label,
                "value", estimate,
                "amount", dailyGrams > 0 ? dailyGrams : 0,
                "detail", String.format(Locale.ROOT, "%.1f g/dia", dailyGrams),
                "cor", Objects.toString(stock.get("cor"), "")
            );
        }).toList();
    }
    private static List<Map<String, Object>> lowStockRows(List<Map<String, Object>> stocks) {
        return stocks.stream()
            .filter(stock -> valor(stock.get("minimoGramas")).signum() > 0
                && valor(stock.get("gramas")).compareTo(valor(stock.get("minimoGramas"))) <= 0)
            .map(stock -> Map.<String, Object>of(
                "label", Objects.toString(stock.get("nome"), "Filamento"),
                "value", Objects.toString(stock.get("gramas"), "0") + " g",
                "amount", numero(stock.get("restante")),
                "detail", "mínimo " + formatNumber(valor(stock.get("minimoGramas"))) + " g",
                "cor", Objects.toString(stock.get("cor"), "")
            ))
            .toList();
    }
    private static List<Map<String, Object>> consumoRows(List<Object[]> source) {
        return source.stream().map(row -> {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("label", Objects.toString(row[0], "Filamento"));
            result.put("amount", valor(row[1]));
            result.put("value", Objects.toString(row[1], "0"));
            result.put("kind", "g");
            if (row.length > 2 && row[2] != null) result.put("cor", row[2].toString());
            return result;
        }).toList();
    }
    private static List<Map<String, Object>> costRows(List<Map<String, Object>> costs) {
        return costs.stream().map(cost -> Map.<String, Object>of(
            "label", Objects.toString(cost.get("nome"), "Custo"),
            "value", Objects.toString(cost.get("valor"), "0"),
            "amount", valor(cost.get("valor")),
            "kind", "R$"
        )).toList();
    }
    private static List<Map<String, Object>> receivingRows(Object[] summary) {
        String[] labels = {"Total a receber", "Atrasado", "Hoje", "Próximos 7 dias", "Próximos 30 dias"};
        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            BigDecimal amount = valor(summary != null && i < summary.length ? summary[i] : null);
            result.add(Map.of(
                "label", labels[i],
                "value", amount.toPlainString(),
                "amount", amount,
                "kind", "R$"
            ));
        }
        return result;
    }

    private static String formatNumber(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private List<Map<String, Object>> montarPlataformas(List<Object[]> linhas) {
        List<Map<String, Object>> resultado = new ArrayList<>();
        for (Object[] linha : linhas) {
            BigDecimal lucro = valor(linha[1]);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("nome", nomePlataforma((String) linha[0]));
            item.put("lucro", lucro);
            item.put("vendas", numero(linha[2]));
            item.put("cor", corPlataforma((String) linha[0]));
            resultado.add(item);
        }
        resultado.sort(Comparator.comparingInt(item -> ordemPlataforma((String) item.get("nome"))));
        BigDecimal maior = resultado.stream().map(item -> (BigDecimal) item.get("lucro"))
            .max(BigDecimal::compareTo).orElse(ZERO);
        resultado.forEach(item -> item.put("largura", percentual((BigDecimal) item.get("lucro"), maior)));
        return resultado;
    }

    private List<Map<String, Object>> montarVendasPorCategoria(List<Object[]> linhas) {
        List<Map<String, Object>> resultado = new ArrayList<>();
        for (Object[] linha : linhas) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("nome", linha[0]);
            item.put("unidades", numero(linha[1]));
            item.put("lucro", valor(linha[2]));
            resultado.add(item);
        }
        return resultado;
    }

    private void adicionarSerieLucro(List<PedidoOrcamento> pagos,Model model, String periodo, LocalDate hoje,
                                     LocalDateTime inicio, LocalDateTime fim, BigDecimal lucroPeriodoAtual) {
        List<String> rotulos = new ArrayList<>();
        List<BigDecimal> valores = new ArrayList<>();
        BigDecimal lucroAtual;
        BigDecimal lucroAnterior;
        String comparacao;

        if (!"tudo".equals(periodo)) {
            int dias = Integer.parseInt(periodo);
            Map<LocalDate, BigDecimal> lucroPorDia = new LinkedHashMap<>();
            for (Object[] linha : dias(inicio, fim)) {
                LocalDate data = LocalDate.of((int) numero(linha[0]), (int) numero(linha[1]), (int) numero(linha[2]));
                lucroPorDia.merge(data, valor(linha[3]), BigDecimal::add);
            }
            pagos.forEach(p -> lucroPorDia.merge(p.getPagoEm().toLocalDate(),p.getLucro(),BigDecimal::add));
            DateTimeFormatter formatoDia = DateTimeFormatter.ofPattern("dd/MM");
            LocalDate primeiroDia = inicio.toLocalDate();
            for (int i = 0; i < dias; i++) {
                LocalDate dia = primeiroDia.plusDays(i);
                rotulos.add(dia.format(formatoDia));
                valores.add(lucroPorDia.getOrDefault(dia, ZERO));
            }
            lucroAtual = lucroPeriodoAtual;
            lucroAnterior = lucroEntre(pagos,inicio.minusDays(dias), inicio);
            comparacao = "vs período anterior";
        } else {
            YearMonth mesAtual = YearMonth.from(hoje);
            LocalDateTime primeiraVenda = historicoRepository.primeiraVendaComLucro();
            var primeiraOutra = outrasVendas == null ? null : outrasVendas.primeiraVendaComLucro();
            if (primeiraOutra != null && (primeiraVenda == null || primeiraOutra.isBefore(primeiraVenda)))
                primeiraVenda = primeiraOutra;
            for (var p:pagos) if(primeiraVenda==null || p.getPagoEm().isBefore(primeiraVenda)) primeiraVenda=p.getPagoEm();
            YearMonth primeiroMes = primeiraVenda == null
                ? mesAtual.minusMonths(5)
                : YearMonth.from(primeiraVenda);
            Map<Integer, BigDecimal> lucroPorMes = new LinkedHashMap<>();
            var linhas = meses(
                primeiroMes.atDay(1).atStartOfDay(), mesAtual.plusMonths(1).atDay(1).atStartOfDay());
            for (Object[] linha : linhas) {
                int chave = Math.toIntExact(numero(linha[0]) * 100 + numero(linha[1]));
                lucroPorMes.merge(chave, valor(linha[2]), BigDecimal::add);
            }

            pagos.forEach(p -> lucroPorMes.merge(p.getPagoEm().getYear()*100+p.getPagoEm().getMonthValue(),p.getLucro(),BigDecimal::add));
            DateTimeFormatter formatoMes = DateTimeFormatter.ofPattern("MMM/yy", Locale.forLanguageTag("pt-BR"));
            for (YearMonth mes = primeiroMes; !mes.isAfter(mesAtual); mes = mes.plusMonths(1)) {
                String rotulo = mes.format(formatoMes).replace(".", "");
                rotulos.add(rotulo.substring(0, 1).toUpperCase(Locale.ROOT) + rotulo.substring(1));
                valores.add(lucroPorMes.getOrDefault(mes.getYear() * 100 + mes.getMonthValue(), ZERO));
            }
            LocalDateTime inicioMesAtual = mesAtual.atDay(1).atStartOfDay();
            LocalDateTime inicioMesAnterior = mesAtual.minusMonths(1).atDay(1).atStartOfDay();
            lucroAtual = lucroEntre(pagos,inicioMesAtual, fim);
            lucroAnterior = lucroEntre(pagos,inicioMesAnterior, inicioMesAtual);
            comparacao = "vs mês anterior";
        }

        int variacao = lucroAnterior.signum() == 0 ? 0 : lucroAtual.subtract(lucroAnterior)
            .multiply(BigDecimal.valueOf(100)).divide(lucroAnterior, 0, RoundingMode.HALF_UP).intValue();
        String textoVariacao = lucroAnterior.signum() == 0
            ? (lucroAtual.signum() > 0 ? "Novas vendas no período" : "Sem vendas no período anterior")
            : (variacao >= 0 ? "+" : "") + variacao + "% " + comparacao;
        model.addAttribute("rotulosLucro", rotulos);
        model.addAttribute("valoresLucro", valores);
        model.addAttribute("variacaoLucro", variacao);
        model.addAttribute("textoVariacaoLucro", textoVariacao);
        model.addAttribute("descricaoPeriodoGrafico", "tudo".equals(periodo)
            ? "Lucro estimado por mês em todo o histórico"
            : "Lucro estimado por dia no período selecionado");
    }

    private String corPlataforma(String codigo) {
        if (codigo == null) return "--dashboard-mercado-livre";
        return switch (codigo) {
            case "TIKTOK", "TIKTOK_SHOP" -> "--dashboard-tiktok";
            case "SHOPEE" -> "--dashboard-shopee";
            case "MERCADO_LIVRE" -> "--dashboard-mercado-livre";
            case "AMAZON" -> "--dashboard-outro";
            case "NENHUMA" -> "--dashboard-sem-plataforma";
            default -> "--dashboard-outro";
        };
    }

    private int ordemPlataforma(String nome) {
        return switch (nome) {
            case "TikTok Shop" -> 0;
            case "Shopee" -> 1;
            case "Mercado Livre" -> 2;
            case "Amazon" -> 3;
            case "Sem plataforma" -> 4;
            default -> 3;
        };
    }

    private List<Map<String, Object>> montarComposicao(List<Object[]> consultas) {
        String[] nomes = {"Filamento", "Falhas", "Energia", "Depreciação", "Embalagem", "Mão de obra", "Manutenção"};
        String[] cores = {"--dashboard-custo-filamento", "--dashboard-custo-falhas", "--dashboard-custo-energia", "--dashboard-custo-depreciacao", "--dashboard-custo-embalagem", "--dashboard-custo-mao-obra", "--dashboard-custo-manutencao"};
        List<Map<String, Object>> resultado = new ArrayList<>();
        Object[] totais = consultas.isEmpty() ? new Object[0] : consultas.getFirst();
        BigDecimal total = ZERO;
        for (int i = 0; i < nomes.length; i++) {
            total = total.add(valor(i < totais.length ? totais[i] : null));
        }
        for (int i = 0; i < nomes.length; i++) {
            BigDecimal custo = valor(i < totais.length ? totais[i] : null);
            int percentual = total.signum() == 0 ? 0 : custo.multiply(BigDecimal.valueOf(100))
                .divide(total, 0, RoundingMode.HALF_UP).intValue();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("nome", nomes[i]);
            item.put("cor", cores[i]);
            item.put("valor", custo);
            item.put("percentual", percentual);
            resultado.add(item);
        }
        return resultado;
    }

    private List<Map<String, Object>> montarImpressoras(List<Object[]> linhas) {
        List<Map<String, Object>> resultado = new ArrayList<>();
        for (Object[] linha : linhas) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("nome", linha[0] == null ? "Impressora sem nome" : linha[0]);
            item.put("horas", BigDecimal.valueOf(numero(linha[1]))
                .divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP));
            item.put("pecas", numero(linha[2]));
            resultado.add(item);
        }
        return resultado;
    }

    private List<Map<String, Object>> montarEstoque(int limite) {
        List<Map<String, Object>> resultado = new ArrayList<>();
        for (Filamento filamento : filamentoService.buscarMenoresSaldos(limite)) {
            BigDecimal estoque = valor(filamento.getEstoqueGramas());
            BigDecimal pesoRolo = valor(filamento.getPesoRoloGramas());
            int restante = pesoRolo.signum() <= 0 ? 0 : estoque.multiply(BigDecimal.valueOf(100))
                .divide(pesoRolo, 0, RoundingMode.HALF_UP).intValue();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("nome", filamento.getCor());
            String codigoCor = filamento.getCodigoCor();
            item.put("cor", codigoCor != null && codigoCor.matches("#[0-9A-Fa-f]{6}")
                ? codigoCor : "#b18e7b");
            item.put("capacidadeGramas", pesoRolo);
            item.put("anelCor", restante <= 34 ? "var(--dashboard-estoque-baixo)" : (restante <= 64 ? "var(--dashboard-estoque-medio)" : "var(--dashboard-estoque-ok)"));
            item.put("gramas", estoque);
            item.put("restante", Math.max(0, Math.min(100, restante)));
            BigDecimal minimo = filamento.getEstoqueMinimoGramas();
            if (minimo == null && pesoRolo.signum() > 0) minimo = pesoRolo.multiply(new BigDecimal("0.40"));
            item.put("minimoGramas", minimo == null ? ZERO : minimo);
            item.put("baixo", minimo != null && minimo.signum() > 0 && estoque.compareTo(minimo) <= 0);
            resultado.add(item);
        }
        return resultado;
    }

    private static List<Map<String, Object>> packagingLowRows(List<br.com.criare3d.models.Embalagem> packages) {
        return packages.stream().filter(p -> p.getEstoqueUnidades() != null && p.getEstoqueMinimoUnidades() != null
                && p.getEstoqueUnidades() <= p.getEstoqueMinimoUnidades())
            .map(p -> Map.<String, Object>of("label", p.getNome(), "value", p.getEstoqueUnidades() + " un.",
                "amount", p.getEstoqueUnidades(), "detail", "mínimo " + p.getEstoqueMinimoUnidades() + " un."))
            .toList();
    }

    private static List<Map<String, Object>> packagingReplenishmentRows(List<br.com.criare3d.models.Embalagem> packages) {
        return packages.stream().filter(p -> p.getEstoqueUnidades() != null && p.getEstoqueMinimoUnidades() != null
                && p.getEstoqueUnidades() < p.getEstoqueMinimoUnidades())
            .map(p -> {
                int needed = p.getEstoqueMinimoUnidades() - p.getEstoqueUnidades();
                return Map.<String, Object>of("label", p.getNome(), "value", needed + " un.", "amount", needed,
                    "detail", "saldo " + p.getEstoqueUnidades() + " · mínimo " + p.getEstoqueMinimoUnidades());
            }).toList();
    }



    private String nomePlataforma(String codigo) {
        if (codigo == null || codigo.isBlank()) return "Sem plataforma";
        return switch (codigo) {
            case "NENHUMA" -> "Sem plataforma";
            case "SHOPEE" -> "Shopee";
            case "TIKTOK", "TIKTOK_SHOP" -> "TikTok Shop";
            case "MERCADO_LIVRE" -> "Mercado Livre";
            case "AMAZON" -> "Amazon";
            default -> codigo;
        };
    }

    private static BigDecimal valor(Object valor) {
        return valor instanceof BigDecimal decimal ? decimal
            : valor instanceof Number numero ? new BigDecimal(numero.toString())
            : ZERO;
    }

    private static long numero(Object valor) {
        return valor instanceof Number number ? number.longValue() : 0;
    }

    private static int percentual(long quantidade, long total) {
        return total <= 0 ? 0 : (int) Math.round((double) quantidade * 100 / total);
    }

    private static int percentual(BigDecimal quantidade, BigDecimal total) {
        if (total.signum() <= 0) return 0;
        int percentual = quantidade.multiply(BigDecimal.valueOf(100))
            .divide(total, 0, RoundingMode.HALF_UP).intValue();
        return Math.max(0, Math.min(100, percentual));
    }
}
