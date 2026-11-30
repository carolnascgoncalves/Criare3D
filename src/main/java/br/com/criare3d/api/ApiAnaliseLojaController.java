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

    public record Periodo(String codigo, LocalDate inicio, LocalDate fim) {}
    public record Base(long registrosDeVenda, long registrosDeVendaAnteriores) {}
    public record Resposta(Periodo periodo, OffsetDateTime geradoEm, Base base,
                           MetricasLojaService.Meta meta, List<AnalisePrecoService.Sugestao> sugestoes) {}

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
        return new Resposta(janela, agora.toOffsetDateTime(), base, meta,
                precos.consultar(empresa, janela.inicio(), janela.fim(), meta.percentual()));
    }

    @GetMapping("/simulacao")
    public PrecoSugeridoService.Conta simular(@AuthenticationPrincipal UsuarioPrincipal usuario,
            @RequestParam String periodo, @RequestParam String chave, @RequestParam BigDecimal preco) {
        var empresa = empresaAutorizada(usuario);
        if (preco.signum() <= 0 || preco.scale() > 2 || preco.compareTo(BigDecimal.valueOf(99999999)) > 0) {
            throw new RegraNegocioException("preco_invalido", "Informe um preço positivo com até duas casas decimais.", HttpStatus.BAD_REQUEST);
        }
        var janela = janela(periodo, LocalDate.now(clock.withZone(ZoneId.of("America/Sao_Paulo"))));
        return precos.simular(empresa, janela.inicio(), janela.fim(), metricas.meta(empresa).percentual(), chave, preco)
                .orElseThrow(() -> new RegraNegocioException("sugestao_indisponivel", "A sugestão já não está disponível neste período.", HttpStatus.NOT_FOUND));
    }

    private UUID empresaAutorizada(UsuarioPrincipal usuario) {
        if (usuario == null || usuario.getTenantId() == null || usuario.getPerfil() == Perfil.ADMIN) {
            throw new RegraNegocioException("empresa_obrigatoria", "Entre com a conta da loja.", HttpStatus.FORBIDDEN);
        }
        var empresa = usuario.getTenantId();
        console.exigirRecurso(empresa, "analise-loja");
        return empresa;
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
