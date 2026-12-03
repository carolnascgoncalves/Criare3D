package br.com.criare3d.controller;

import br.com.criare3d.security.UsuarioPrincipal;
import br.com.criare3d.service.AdminConsoleService;
import br.com.criare3d.service.HistoricoCalculoService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import java.util.UUID;

@Controller
public class OrcamentoController {
    private final HistoricoCalculoService historicoCalculoService;
    private final AdminConsoleService adminConsole;

    public OrcamentoController(HistoricoCalculoService historicoCalculoService, AdminConsoleService adminConsole) {
        this.historicoCalculoService = historicoCalculoService;
        this.adminConsole = adminConsole;
    }

    @GetMapping("/historico/{id}/orcamento")
    public ModelAndView abrirOrcamento(@PathVariable UUID id,
                                       @AuthenticationPrincipal UsuarioPrincipal usuario) {
        if (usuario == null || usuario.getTenantId() == null || !adminConsole.temRecurso(usuario.getTenantId(), "orcamentos")) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Orçamentos não disponível para esta empresa."
            );
        }
        return new ModelAndView("redirect:/orcamentos/novo?calculo=" + id);
    }
}