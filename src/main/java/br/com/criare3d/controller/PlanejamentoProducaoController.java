package br.com.criare3d.controller;

import br.com.criare3d.security.UsuarioPrincipal;
import br.com.criare3d.service.AdminConsoleService;
import br.com.criare3d.repository.PlanejamentoProducaoRepository;
import br.com.criare3d.service.PlanejamentoProducaoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.util.UUID;

@Controller
public class PlanejamentoProducaoController {
    @Autowired
    private PlanejamentoProducaoRepository planos;
    @Autowired
    private PlanejamentoProducaoService service;
    @Autowired
    private br.com.criare3d.repository.ItemPedidoRepository itensPedido;
    @Autowired
    private AdminConsoleService adminConsole;

    @GetMapping("/simulacao/planejamentos")
    public ModelAndView listar(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "false") boolean concluidos,
                               @AuthenticationPrincipal UsuarioPrincipal usuario) {
        if (usuario == null || usuario.getTenantId() == null || !adminConsole.temRecurso(usuario.getTenantId(), "planejamento")) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Planejamento não disponível para esta empresa."
            );
        }
        var pagina = concluidos ? planos.findByCanceladoFalseAndConcluidoTrueOrderByInicioDesc(PageRequest.of(Math.max(0, page), 20)) : planos.findByCanceladoFalseAndConcluidoFalseOrderByInicioAsc(PageRequest.of(Math.max(0, page), 20));
        var pedidos = new java.util.HashMap<UUID, UUID>();
        if (!pagina.isEmpty())
            for (var linha : itensPedido.vinculosPlanejamento(pagina.stream().map(p -> p.getId()).toList()))
                pedidos.put((UUID) linha[0], (UUID) linha[1]);
        return new ModelAndView("simulacao/planejamentos").addObject("pagina", pagina).addObject("pedidos", pedidos).addObject("concluidos", concluidos);
    }

    @PostMapping("/simulacao/planejamentos")
    public String salvar(@RequestParam UUID calculoId, @RequestParam int unidades, @RequestParam int capacidade,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime inicio,
                         @RequestParam(defaultValue = "10") int intervalo, @RequestParam(defaultValue = "10") int folga, RedirectAttributes flash,
                         @AuthenticationPrincipal UsuarioPrincipal usuario) {
        if (usuario == null || usuario.getTenantId() == null || !adminConsole.temRecurso(usuario.getTenantId(), "planejamento")) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Planejamento não disponível para esta empresa."
            );
        }
        try {
            service.salvar(calculoId, unidades, capacidade, inicio, intervalo, folga);
            flash.addFlashAttribute("mensagemSucesso", "Planejamento salvo. O início considera os trabalhos anteriores da mesma impressora.");
        } catch (IllegalArgumentException | ArithmeticException e) {
            flash.addFlashAttribute("mensagemErro", e.getMessage());
            return "redirect:/simulacao";
        }
        return "redirect:/simulacao/planejamentos";
    }

    @PostMapping("/simulacao/planejamentos/{id}/cancelar")
    public String cancelar(@PathVariable UUID id, @AuthenticationPrincipal UsuarioPrincipal usuario, RedirectAttributes flash) {
        if (usuario == null || usuario.getTenantId() == null || !adminConsole.temRecurso(usuario.getTenantId(), "planejamento")) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Planejamento não disponível para esta empresa."
            );
        }
        try {
            service.cancelar(id);
            flash.addFlashAttribute("mensagemSucesso", "Planejamento cancelado. Os demais horários foram preservados.");
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("mensagemErro", e.getMessage());
        }
        return "redirect:/simulacao/planejamentos";
    }
}
