package br.com.criare3d.controller;

import br.com.criare3d.security.UsuarioPrincipal;
import br.com.criare3d.service.AdminConsoleService;
import br.com.criare3d.service.DashboardDadosService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class DashboardController {
    private final DashboardDadosService dashboard;
    private final AdminConsoleService adminConsole;

    public DashboardController(DashboardDadosService dashboard, AdminConsoleService adminConsole) {
        this.dashboard = dashboard;
        this.adminConsole = adminConsole;
    }

    @GetMapping("/dashboard")
    public String dashboard(@RequestParam(defaultValue = "30") String periodo,
                            @AuthenticationPrincipal UsuarioPrincipal usuario,
                            Model model) {
        if (usuario == null || usuario.getTenantId() == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Usuário não autenticado."
            );
        }
        if (!adminConsole.temRecurso(usuario.getTenantId(), "dashboard")) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Dashboard não disponível para esta empresa."
            );
        }
        model.addAllAttributes(dashboard.buscar(periodo));
        return "dashboard/index";
    }
}