package br.com.criare3d.api;

import br.com.criare3d.dto.ClienteAdminResumo;
import br.com.criare3d.dto.ClienteAdminRequest;
import br.com.criare3d.models.enums.Perfil;
import br.com.criare3d.security.UsuarioPrincipal;
import br.com.criare3d.service.AdminConsoleService;
import br.com.criare3d.service.AdminVisaoGeralService;
import br.com.criare3d.service.ClienteAdminService;
import br.com.criare3d.service.SuporteService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Base64;

@RestController
@RequestMapping("/api/v1/admin")
public class ApiAdminController {
    private final AdminVisaoGeralService visao;
    private final ClienteAdminService clientes;
    private final AdminConsoleService console;
    private final SuporteService suporte;

    public ApiAdminController(AdminVisaoGeralService visao, ClienteAdminService clientes,
                              AdminConsoleService console, SuporteService suporte) {
        this.visao = visao;
        this.clientes = clientes;
        this.console = console;
        this.suporte = suporte;
    }

    @GetMapping("/overview")
    public AdminVisaoGeralService.VisaoGeral overview(
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        exigirAdmin(usuario);
        return visao.geral();
    }

    @GetMapping({"/clients", "/companies"})
    public List<ClienteAdminResumo> clients(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        exigirAdmin(usuario);
        return clientes.listar();
    }

    @GetMapping({"/clients/{id}", "/companies/{id}"})
    public AdminVisaoGeralService.Detalhe client(
            @AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable UUID id) {
        exigirAdmin(usuario);
        return visao.detalhe(id);
    }

    @GetMapping("/companies/export")
    public Map<String, String> exportCompanies(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        exigirAdmin(usuario);
        StringBuilder csv = new StringBuilder("nome,identificador,email,ativo,calculos,ultimo_acesso\r\n");
        for (ClienteAdminResumo empresa : clientes.listar()) {
            csv.append(csv(empresa.getNome())).append(',')
                    .append(csv(empresa.getSlug())).append(',')
                    .append(csv(empresa.getEmail())).append(',')
                    .append(Boolean.TRUE.equals(empresa.getAtivo())).append(',')
                    .append(empresa.getQuantidadeCalculos() == null ? 0 : empresa.getQuantidadeCalculos()).append(',')
                    .append(csv(empresa.getUltimoAcesso() == null ? "" : empresa.getUltimoAcesso().toString()))
                    .append("\r\n");
        }
        return Map.of("csv", csv.toString());
    }

    @PostMapping(value = "/companies", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ClienteAdminService.ClienteCriado createCompany(
            @AuthenticationPrincipal UsuarioPrincipal usuario,
            @Valid @RequestPart("dados") ClienteAdminRequest dados,
            @RequestPart(value = "logo", required = false) MultipartFile logo) {
        exigirAdmin(usuario);
        var criado = clientes.criar(dados, logo);
        console.registrar(criado.tenantId(), usuario.getUsuarioId(), "cadastro",
                "Empresa cadastrada", dados.getNome());
        return criado;
    }

    @PostMapping(value = "/companies", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ClienteAdminService.ClienteCriado createCompanyJson(
            @AuthenticationPrincipal UsuarioPrincipal usuario, @Valid @RequestBody NovaEmpresaJson body) {
        exigirAdmin(usuario);
        var criado = clientes.criar(body.dados(), decodificarImagem(body.logoBase64()));
        console.registrar(criado.tenantId(), usuario.getUsuarioId(), "cadastro",
                "Empresa cadastrada", body.dados().getNome());
        return criado;
    }

    @PutMapping(value = "/companies/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Void> updateCompany(
            @AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable UUID id,
            @Valid @RequestPart("dados") ClienteAdminRequest dados,
            @RequestPart(value = "logo", required = false) MultipartFile logo,
            @RequestParam(defaultValue = "false") boolean removerLogo) {
        exigirAdmin(usuario);
        clientes.atualizar(id, dados, logo, removerLogo);
        console.registrar(id, usuario.getUsuarioId(), "empresa", "Empresa atualizada", dados.getNome());
        return ResponseEntity.noContent().build();
    }

    @PutMapping(value = "/companies/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> updateCompanyJson(
            @AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable UUID id,
            @Valid @RequestBody EditarEmpresaJson body) {
        exigirAdmin(usuario);
        clientes.atualizar(id, body.dados(), null, false);
        console.registrar(id, usuario.getUsuarioId(), "empresa", "Empresa atualizada", body.dados().getNome());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/companies/{id}/form")
    public ClienteAdminRequest companyForm(@AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable UUID id) {
        exigirAdmin(usuario);
        return clientes.carregarFormulario(id);
    }

    @PostMapping("/companies/{id}/password")
    public SenhaTemporaria resetPassword(@AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable UUID id) {
        exigirAdmin(usuario);
        String email = clientes.carregarFormulario(id).getEmail();
        String senha = clientes.gerarNovaSenhaTemporaria(id);
        console.registrar(id, usuario.getUsuarioId(), "senha", "Senha temporária gerada", email);
        return new SenhaTemporaria(email, senha);
    }

    @PostMapping("/companies/{id}/status")
    public StatusEmpresa toggleCompany(@AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable UUID id) {
        exigirAdmin(usuario);
        boolean ativo = clientes.alternarAtivo(id);
        console.registrar(id, usuario.getUsuarioId(), "status", ativo ? "Empresa ativada" : "Empresa desativada", "");
        return new StatusEmpresa(ativo);
    }

    @PostMapping("/companies/{id}/support")
    public AdminConsoleService.EmpresaSuporte supportPreview(
            @AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable UUID id,
            @RequestBody(required = false) MotivoSuporte body) {
        exigirAdmin(usuario);
        return console.iniciarSuporte(id, usuario.getUsuarioId(), body == null ? "" : body.motivo());
    }

    @GetMapping("/companies/{id}/configuration")
    public AdminConsoleService.ConfiguracaoEmpresa companyConfiguration(
            @AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable UUID id) {
        exigirAdmin(usuario);
        return console.configuracao(id);
    }

    @PutMapping("/companies/{id}/configuration")
    public AdminConsoleService.ConfiguracaoEmpresa saveCompanyConfiguration(
            @AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable UUID id,
            @RequestBody AdminConsoleService.ConfiguracaoEmpresa configuracao) {
        exigirAdmin(usuario);
        return console.salvarConfiguracao(id, usuario.getUsuarioId(), configuracao);
    }

    @PostMapping(value = "/colors/suggest", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ClienteAdminService.SugestaoTema suggestColors(
            @AuthenticationPrincipal UsuarioPrincipal usuario,
            @RequestPart("imagem") MultipartFile imagem) {
        exigirAdmin(usuario);
        return clientes.sugerirTema(imagem);
    }

    @PostMapping(value = "/colors/suggest", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ClienteAdminService.SugestaoTema suggestColorsJson(
            @AuthenticationPrincipal UsuarioPrincipal usuario, @RequestBody ImagemJson imagem) {
        exigirAdmin(usuario);
        return clientes.sugerirTema(decodificarImagem(imagem.base64()));
    }

    @GetMapping("/activity")
    public List<AdminConsoleService.Evento> activity(
            @AuthenticationPrincipal UsuarioPrincipal usuario,
            @RequestParam(required = false) UUID empresaId,
            @RequestParam(required = false) String tipo,
            @RequestParam(defaultValue = "100") int limite) {
        exigirAdmin(usuario);
        return console.atividade(empresaId, tipo, limite);
    }

    @GetMapping("/support")
    public List<SuporteService.ChamadoAdmin> support(@AuthenticationPrincipal UsuarioPrincipal usuario,
                                                     @RequestParam(defaultValue = "100") int limite) {
        exigirAdmin(usuario);
        return suporte.listar(limite);
    }

    @GetMapping("/support/{id}/attachment")
    public SuporteService.Anexo supportAttachment(@AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable UUID id) {
        exigirAdmin(usuario);
        var anexo = suporte.buscarAnexo(id);
        if (anexo == null) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND);
        return anexo;
    }

    @GetMapping("/announcements")
    public List<AdminConsoleService.Aviso> announcements(@AuthenticationPrincipal UsuarioPrincipal usuario) {
        exigirAdmin(usuario);
        return console.avisosAdmin();
    }

    @PostMapping("/announcements")
    public AdminConsoleService.Aviso createAnnouncement(
            @AuthenticationPrincipal UsuarioPrincipal usuario, @RequestBody NovoAviso aviso) {
        exigirAdmin(usuario);
        return console.criarAviso(usuario.getUsuarioId(), aviso.titulo(), aviso.mensagem(), aviso.fim(), aviso.gravidade());
    }

    @DeleteMapping("/announcements/{id}")
    public ResponseEntity<Void> deactivateAnnouncement(
            @AuthenticationPrincipal UsuarioPrincipal usuario, @PathVariable UUID id) {
        exigirAdmin(usuario);
        console.desativarAviso(id, usuario.getUsuarioId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/announcement")
    public List<AdminConsoleService.Aviso> currentAnnouncement(
            @AuthenticationPrincipal UsuarioPrincipal usuario) {
        if (usuario == null || usuario.getPerfil() == Perfil.ADMIN || usuario.getTenantId() == null)
            return List.of();
        return console.avisosAtivos();
    }

    public record SenhaTemporaria(String email, String senha) {}
    public record StatusEmpresa(boolean ativo) {}
    public record MotivoSuporte(String motivo) {}
    public record NovoAviso(String titulo, String mensagem, java.time.Instant fim, String gravidade) {}
    public record NovaEmpresaJson(@Valid ClienteAdminRequest dados, String logoBase64) {}
    public record EditarEmpresaJson(@Valid ClienteAdminRequest dados) {}
    public record ImagemJson(String base64) {}

    private byte[] decodificarImagem(String base64) {
        if (base64 == null || base64.isBlank()) return null;
        if (base64.length() > 7_000_000) throw new IllegalArgumentException("O logo deve ter no máximo 5 MB.");
        String conteudo = base64.contains(",") ? base64.substring(base64.indexOf(',') + 1) : base64;
        try {
            return Base64.getDecoder().decode(conteudo);
        } catch (IllegalArgumentException erro) {
            throw new IllegalArgumentException("A imagem enviada está inválida.");
        }
    }

    private void exigirAdmin(UsuarioPrincipal usuario) {
        if (usuario == null || usuario.getPerfil() != Perfil.ADMIN)
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Acesso restrito à administração.");
    }

    private String csv(String value) {
        if (value == null) return "\"\"";
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
