package br.com.criare3d.api;

import br.com.criare3d.dto.FreteRequest;
import br.com.criare3d.exception.RegraNegocioException;
import br.com.criare3d.security.UsuarioPrincipal;
import br.com.criare3d.service.AdminConsoleService;
import br.com.criare3d.service.MelhorEnvioService;
import br.com.criare3d.service.OrcamentoPedidoService;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/orcamentos/{id}/frete")
@RequiredArgsConstructor
public class ApiFreteOrcamentoController {
    private final MelhorEnvioService envio;
    private final OrcamentoPedidoService pedidos;
    private final ApiOrcamentosController orcamentos;
    private final AdminConsoleService console;
    private final Cache<UUID, Cotacao> cotacoes = Caffeine.newBuilder()
        .maximumSize(2_000).expireAfterWrite(Duration.ofMinutes(10)).build();

    private record Cotacao(UUID empresa, UUID pedido, long revisao, String ambiente, List<MelhorEnvioService.Opcao> opcoes) {}
    public record Opcoes(UUID cotacao, List<MelhorEnvioService.Opcao> opcoes) {}
    public record Escolha(@NotNull UUID cotacao, @NotNull @Min(0) Integer opcao) {}

    @PostMapping
    public Opcoes cotar(@PathVariable UUID id, @Valid @RequestBody FreteRequest dados,
                       @AuthenticationPrincipal UsuarioPrincipal usuario) {
        var empresa = exigirFrete(usuario);
        var pedido = pedidos.buscar(id);
        if (!pedido.getStatus().isEditavel() || pedido.isArquivado())
            throw new IllegalArgumentException("Volte o orçamento para edição antes de alterar o frete.");
        var opcoes = List.copyOf(envio.cotar(dados, pedido.getSubtotal().subtract(pedido.getDesconto())));
        var chave = UUID.randomUUID();
        cotacoes.put(chave, new Cotacao(empresa, id, pedido.getRevisao(), envio.ambiente(), opcoes));
        return new Opcoes(chave, opcoes);
    }

    @PostMapping("/aplicar")
    public ApiOrcamentosController.Detalhe aplicar(@PathVariable UUID id, @Valid @RequestBody Escolha escolha,
                                                  @AuthenticationPrincipal UsuarioPrincipal usuario) {
        var empresa = exigirFrete(usuario);
        var cotacao = cotacoes.getIfPresent(escolha.cotacao());
        if (cotacao == null || !empresa.equals(cotacao.empresa()) || !id.equals(cotacao.pedido())
                || !envio.ambiente().equals(cotacao.ambiente()) || escolha.opcao() >= cotacao.opcoes().size())
            throw new IllegalArgumentException("A cotação está inválida ou expirou. Consulte o frete novamente.");
        pedidos.aplicarFrete(id, cotacao.revisao(), cotacao.opcoes().get(escolha.opcao()).preco());
        cotacoes.invalidate(escolha.cotacao());
        return orcamentos.abrir(id);
    }

    private UUID exigirFrete(UsuarioPrincipal usuario) {
        if (usuario == null || usuario.getTenantId() == null)
            throw new RegraNegocioException("empresa_obrigatoria", "Entre com a conta da loja.", HttpStatus.FORBIDDEN);
        var empresa = usuario.getTenantId();
        console.exigirRecurso(empresa, "orcamentos");
        console.exigirRecurso(empresa, "frete");
        return empresa;
    }
}
