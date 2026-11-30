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

import java.time.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/tenant/analise")
@RequiredArgsConstructor
public class ApiAnaliseLojaController {
    private final AdminConsoleService console;
    private final MetricasLojaService metricas;
    private final Clock clock;

    public record Periodo(String codigo, LocalDate inicio, LocalDate fim) {}
    public record Base(long registrosDeVenda, long registrosDeVendaAnteriores) {}
    public record Resposta(Periodo periodo, OffsetDateTime geradoEm, Base base,
                           MetricasLojaService.Meta meta, List<?> sugestoes) {}

    @GetMapping
    public Resposta consultar(@AuthenticationPrincipal UsuarioPrincipal usuario,
                              @RequestParam(defaultValue = "30d") String periodo) {
        if (usuario == null || usuario.getTenantId() == null || usuario.getPerfil() == Perfil.ADMIN) {
            throw new RegraNegocioException("empresa_obrigatoria", "Entre com a conta da loja.", HttpStatus.FORBIDDEN);
        }
        var empresa = usuario.getTenantId();
        console.exigirRecurso(empresa, "analise-loja");
        int dias = switch (periodo) {
            case "7d" -> 7;
            case "30d" -> 30;
            case "90d" -> 90;
            default -> throw new RegraNegocioException("periodo_invalido", "Escolha 7, 30 ou 90 dias.", HttpStatus.BAD_REQUEST);
        };
        var agora = clock.instant().atZone(ZoneId.of("America/Sao_Paulo"));
        var fim = agora.toLocalDate().minusDays(1);
        var inicio = fim.minusDays(dias - 1);
        var base = new Base(metricas.contarRegistrosDeVenda(empresa, inicio, fim),
                metricas.contarRegistrosDeVenda(empresa, inicio.minusDays(dias), inicio.minusDays(1)));
        return new Resposta(new Periodo(periodo, inicio, fim), agora.toOffsetDateTime(), base, metricas.meta(empresa), List.of());
    }
}
