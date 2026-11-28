package br.com.criare3d.controller;

import br.com.criare3d.service.AdminVisaoGeralService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.UUID;

@Controller
public class AdminPlataformaController {
    private final AdminVisaoGeralService visaoGeral;

    public AdminPlataformaController(AdminVisaoGeralService visaoGeral) {
        this.visaoGeral = visaoGeral;
    }

    @GetMapping("/admin")
    public String visaoGeral(Model model) {
        model.addAttribute("visao", visaoGeral.geral());
        return "admin/visao-geral";
    }

    @GetMapping("/clientes/{id}")
    public String cliente(@PathVariable UUID id, Model model) {
        model.addAttribute("detalhe", visaoGeral.detalhe(id));
        return "admin/cliente-detalhe";
    }
}
