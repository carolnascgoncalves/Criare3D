package br.com.criare3d.api;

import br.com.criare3d.models.enums.Perfil;
import br.com.criare3d.security.UsuarioPrincipal;
import br.com.criare3d.service.AdminConsoleService;
import br.com.criare3d.service.MetricasLojaService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import br.com.criare3d.exception.RegraNegocioException;

import br.com.criare3d.service.AnalisePrecoService;
import br.com.criare3d.service.AnaliseOperacaoService;
import br.com.criare3d.service.PrecoSugeridoService;
import java.math.BigDecimal;
import java.util.UUID;
import java.time.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/tenant/analise")
@RequiredArgsConstructor
public class ApiAnaliseLojaController {
    private final AdminConsoleService console;
    private final MetricasLojaService metricas;
    private final Clock clock;
    private final AnalisePrecoService precos;
    private final AnaliseOperacaoService operacoes;

    public record Periodo(String codigo, LocalDate inicio, LocalDate fim) {}
    public record Base(long registrosDeVenda, long registrosDeVendaAnteriores) {}
    public record Resumo(String origem, List<String> paragrafos) {}
    public record Resposta(Periodo periodo, OffsetDateTime geradoEm, Base base,
                           MetricasLojaService.Meta meta, List<AnalisePrecoService.Sugestao> sugestoes,
                           AnaliseOperacaoService.Operacao operacao, Resumo resumo, List<String> ordem) {}

    @GetMapping
    public Resposta consultar(@AuthenticationPrincipal UsuarioPrincipal usuario,
                              @RequestParam(defaultValue = "30d") String periodo) {
        var empresa = empresaAutorizada(usuario);
        var agora = clock.instant().atZone(ZoneId.of("America/Sao_Paulo"));
        var janela = janela(periodo, agora.toLocalDate());
        long dias = java.time.temporal.ChronoUnit.DAYS.between(janela.inicio(), janela.fim()) + 1;
        var base = new Base(metricas.contarRegistrosDeVenda(empresa, janela.inicio(), janela.fim()),
                metricas.contarRegistrosDeVenda(empresa, janela.inicio().minusDays(dias), janela.inicio().minusDays(1)));
        var meta = metricas.meta(empresa);
        var adiadas = operacoes.adiadas(empresa, agora.toLocalDate());
        var operacao = operacoes.consultar(empresa, janela.inicio(), janela.fim());
        var visiveis = new AnaliseOperacaoService.Operacao(operacao.atual(), operacao.anterior(),
                operacao.horas().stream().filter(s -> !adiadas.contains("horas:" + s.item())).toList(),
                operacao.estoque().stream().filter(s -> !adiadas.contains("estoque:" + s.item())).toList(),
                operacao.reposicao().stream().filter(s -> !adiadas.contains("reposicao:" + s.item())).toList());
        var precosVisiveis = precos.consultar(empresa, janela.inicio(), agora.toLocalDate(), meta.percentual()).stream()
                .filter(s -> !adiadas.contains(s.chave())).toList();
        var prioridades = priorizar(visiveis, precosVisiveis);
        var resumo = resumir(base, visiveis, prioridades);
        return new Resposta(janela, agora.toOffsetDateTime(), base, meta, precosVisiveis, visiveis, resumo,
                prioridades.stream().map(Prioridade::chave).toList());
    }

    private record Prioridade(String chave, int grupo, BigDecimal peso, String acao) {}

    private List<Prioridade> priorizar(AnaliseOperacaoService.Operacao op, List<AnalisePrecoService.Sugestao> precos) {
        var lista = new java.util.ArrayList<Prioridade>();
        for (var p : precos) {
            var ganho = p.simulado().lucro() == null ? p.lucroAtual().negate() : p.simulado().lucro().subtract(p.lucroAtual());
            var alta = p.vendas() >= 10 && p.origemValores().equals("reais");
            var peso = ganho.max(BigDecimal.ZERO).multiply(BigDecimal.valueOf(p.unidades() * (alta ? 1.0 : 0.5)));
            int grupo = p.lucroAtual().signum() < 0 && p.origemValores().equals("reais") ? 0 : 1;
            lista.add(new Prioridade(p.chave(), grupo, peso, "Comece por " + p.nome() + ". Abra a sugestão para simular um preço."));
        }
        for (var h : op.horas()) {
            var ganho = h.mediana().subtract(h.lucroHora()).multiply(h.horas());
            var peso = h.reais() && h.registros() >= 10 ? ganho : ganho.multiply(BigDecimal.valueOf(0.5));
            lista.add(new Prioridade("horas:" + h.item(), 1, peso, "Confira o tempo de impressão de " + h.nome() + ". Essa peça rende menos por hora de máquina."));
        }
        // Capital em estoque é ordenado separadamente das oportunidades de ganho no período.
        for (var e : op.estoque()) lista.add(new Prioridade("estoque:" + e.item(), 2, e.valor(),
                "Veja se vale divulgar " + e.nome() + " antes de imprimir mais unidades."));
        lista.sort(java.util.Comparator.comparingInt(Prioridade::grupo)
                .thenComparing(Prioridade::peso, java.util.Comparator.reverseOrder()).thenComparing(Prioridade::chave));
        return lista;
    }

    private Resumo resumir(Base base, AnaliseOperacaoService.Operacao op, List<Prioridade> itens) {
        var atual = op.atual();
        var moeda = java.text.NumberFormat.getCurrencyInstance(java.util.Locale.forLanguageTag("pt-BR"));
        var texto = new java.util.ArrayList<String>();
        if (base.registrosDeVenda() == 0) texto.add("Nenhuma venda nos dias completos do período.");
        else if (atual.lucro() == null) texto.add("As vendas do período ainda precisam de informações de custo para calcular o lucro.");
        else {
            String descricao = atual.registrosReais() < atual.registros() ? "O lucro estimado" : "O lucro";
            texto.add(descricao + " das vendas com custo conhecido foi de " + moeda.format(atual.lucro()) + ". A conta inclui "
                    + atual.registros() + " de " + base.registrosDeVenda() + " registros de venda.");
        }
        if (atual != null && atual.lucro() != null && op.anterior() != null && op.anterior().lucro() != null) {
            var diferenca = atual.lucro().subtract(op.anterior().lucro());
            if (diferenca.signum() != 0) texto.add("Nas vendas com custo conhecido, o lucro ficou " + moeda.format(diferenca.abs())
                    + (diferenca.signum() > 0 ? " acima" : " abaixo") + " do período anterior.");
        }
        if (!itens.isEmpty()) texto.add(itens.getFirst().acao());
        return new Resumo("texto-modelo", texto);
    }

    @PostMapping("/{chave}/adiar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void adiar(@AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable String chave,
                      @RequestParam(defaultValue = "30d") String periodo) {
        var empresa = empresaAutorizada(usuario);
        var hoje = LocalDate.now(clock.withZone(ZoneId.of("America/Sao_Paulo")));
        if (operacoes.adiadas(empresa, hoje).contains(chave)) return;
        var analise = consultar(usuario, periodo);
        boolean existe = analise.sugestoes().stream().anyMatch(s -> s.chave().equals(chave))
                || analise.operacao().horas().stream().anyMatch(s -> chave.equals("horas:" + s.item()))
                || analise.operacao().estoque().stream().anyMatch(s -> chave.equals("estoque:" + s.item()));
        if (!existe) throw new RegraNegocioException("sugestao_indisponivel", "Sugestão indisponível.", HttpStatus.NOT_FOUND);
        operacoes.adiar(empresa,chave,hoje.plusDays(30));
    }

    @DeleteMapping("/{chave}/adiar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void desfazer(@AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable String chave) {
        operacoes.desfazer(empresaAutorizada(usuario),chave);
    }

    @GetMapping("/simulacao")
    public PrecoSugeridoService.Conta simular(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @RequestParam String periodo, @RequestParam String chave, @RequestParam BigDecimal preco) {
        var empresa = empresaAutorizada(usuario);
        if (preco.signum() <= 0 || preco.scale() > 2 || preco.compareTo(BigDecimal.valueOf(99999999)) > 0) {
            throw new RegraNegocioException("preco_invalido", "Informe um preço positivo com até duas casas decimais.", HttpStatus.BAD_REQUEST);
        }
        var hoje = LocalDate.now(clock.withZone(ZoneId.of("America/Sao_Paulo")));
        var janela = janela(periodo, hoje);
        return precos.simular(empresa, janela.inicio(), hoje, metricas.meta(empresa).percentual(), chave, preco)
                .orElseThrow(() -> new RegraNegocioException("sugestao_indisponivel", "A sugestão já não está disponível neste período.", HttpStatus.NOT_FOUND));
    }

    public record Previa(BigDecimal margem, BigDecimal meta, long vendas) {}

    @GetMapping("/previa")
    public Previa previa(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        var empresa = empresaDaConta(usuario);
        var hoje = LocalDate.now(clock.withZone(ZoneId.of("America/Sao_Paulo")));
        var dados = operacoes.indicadores(empresa, hoje.minusDays(30), hoje.minusDays(1));
        return new Previa(dados.margem(), metricas.meta(empresa).percentual(), dados.registros());
    }

    private UUID empresaAutorizada(UsuarioPrincipal usuario) {
        var empresa = empresaDaConta(usuario);
        console.exigirRecurso(empresa, "analise-loja");
        return empresa;
    }

    private UUID empresaDaConta(UsuarioPrincipal usuario) {
        if (usuario == null || usuario.getTenantId() == null || usuario.getPerfil() == Perfil.ADMIN) {
            throw new RegraNegocioException("empresa_obrigatoria", "Entre com a conta da loja.", HttpStatus.FORBIDDEN);
        }
        return usuario.getTenantId();
    }

    private Periodo janela(String periodo, LocalDate hoje) {
        int dias = switch (periodo) {
            case "7d" -> 7;
            case "30d" -> 30;
            case "90d" -> 90;
            default -> throw new RegraNegocioException("periodo_invalido", "Escolha 7, 30 ou 90 dias.", HttpStatus.BAD_REQUEST);
        };
        return new Periodo(periodo, hoje.minusDays(dias), hoje.minusDays(1));
    }
}
