package br.com.criare3d.service;

import br.com.criare3d.dto.ClienteAdminRequest;
import br.com.criare3d.dto.ClienteAdminResumo;
import br.com.criare3d.models.Tenant;
import br.com.criare3d.models.Usuario;
import br.com.criare3d.models.enums.Perfil;
import br.com.criare3d.repository.TenantRepository;
import br.com.criare3d.repository.UsuarioRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.security.SecureRandom;
import java.util.*;

@Service
@Transactional
public class ClienteAdminService {
    private final java.time.Clock clock;
    private static final int LOGO_MAX_BYTES = 5_000_000;
    private static final int LOGO_MAX_LADO = 1024;
    private static final int IMAGEM_MAX_LADO_ORIGINAL = 12_000;
    private static final SecureRandom GERADOR = new SecureRandom();

    private final TenantRepository tenantRepository;
    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final TenantTemaCache tenantTemaCache;

    public ClienteAdminService(TenantRepository tenantRepository,
                               UsuarioRepository usuarioRepository,
                               PasswordEncoder passwordEncoder,
                               JdbcTemplate jdbcTemplate,
                               TenantTemaCache tenantTemaCache, java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
        this.tenantRepository = tenantRepository;
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
        this.tenantTemaCache = tenantTemaCache;
    }

    @Transactional(readOnly = true)
    public List<ClienteAdminResumo> listar() {
        return tenantRepository.listarClientesAdmin();
    }

    @Transactional(readOnly = true)
    public ClienteAdminRequest carregarFormulario(UUID id) {
        Tenant tenant = buscarTenant(id);
        Usuario usuario = usuarioRepository.findByTenant_IdAndPerfil(id, Perfil.USER)
            .orElseThrow(() -> new IllegalStateException("Este cliente ainda não possui uma conta de acesso."));

        ClienteAdminRequest request = new ClienteAdminRequest();
        request.setNome(tenant.getNome());
        request.setSlug(tenant.getSlug());
        request.setEmail(usuario.getEmail());
        request.setCorPrimaria(tenant.getCorPrimaria());
        request.setCorDestaque(tenant.getCorDestaque());
        request.setCorFundo(tenant.getCorFundo());
        request.setAtivo(tenant.isAtivo());
        return request;
    }

    @Transactional(readOnly = true)
    public boolean temLogo(UUID id) {
        Tenant tenant = buscarTenant(id);
        return tenant.getLogo() != null && tenant.getLogo().length > 0;
    }

    public ClienteCriado criar(ClienteAdminRequest request, MultipartFile arquivoLogo) {
        return criar(request, arquivoPresente(arquivoLogo) ? lerLogoPng(arquivoLogo) : null);
    }

    public ClienteCriado criar(ClienteAdminRequest request, byte[] logoBytes) {
        normalizar(request);
        validarTema(request);
        validarNovoSlug(request.getSlug());
        validarNovoEmail(request.getEmail());

        Tenant tenant = new Tenant();
        atualizarTema(tenant, request);
        tenant.setSlug(request.getSlug());
        tenant.setAtivo(request.isAtivo());
        tenant.setTemaVersao(1L);
        if (logoBytes != null && logoBytes.length > 0) tenant.setLogo(validarLogo(logoBytes));
        Tenant tenantSalvo = tenantRepository.saveAndFlush(tenant);

        String senhaTemporaria = gerarSenhaTemporaria();
        Usuario usuario = Usuario.builder()
            .email(request.getEmail())
            .password(passwordEncoder.encode(senhaTemporaria))
            .perfil(Perfil.USER)
            .trocaSenhaObrigatoria(true)
            .tenant(tenantSalvo)
            .build();
        usuarioRepository.save(usuario);

        return new ClienteCriado(tenantSalvo.getId(), usuario.getEmail(), senhaTemporaria);
    }

    public void atualizar(UUID id, ClienteAdminRequest request, MultipartFile arquivoLogo,
                          boolean removerLogo) {
        normalizar(request);
        validarTema(request);
        Tenant tenant = buscarTenant(id);
        validarSlugParaEdicao(request.getSlug(), tenant);

        Usuario usuario = usuarioRepository.findByTenant_IdAndPerfil(id, Perfil.USER)
            .orElseThrow(() -> new IllegalStateException("Este cliente ainda não possui uma conta de acesso."));
        validarEmailParaEdicao(request.getEmail(), usuario);

        exigirNaoExcluido(tenant);
        byte[] logoAnterior = tenant.getLogo();
        byte[] logoNovo = logoAnterior;
        if (removerLogo) logoNovo = null;
        else if (arquivoPresente(arquivoLogo)) logoNovo = lerLogoPng(arquivoLogo);

        boolean alterouIdentidade = !mesmo(tenant.getNome(), request.getNome())
            || !mesmo(tenant.getCorPrimaria(), request.getCorPrimaria())
            || !mesmo(tenant.getCorDestaque(), request.getCorDestaque())
            || !mesmo(tenant.getCorFundo(), request.getCorFundo())
            || !Arrays.equals(logoAnterior, logoNovo);

        tenant.setNome(request.getNome());
        tenant.setSlug(request.getSlug());
        tenant.setCorPrimaria(request.getCorPrimaria());
        tenant.setCorDestaque(request.getCorDestaque());
        tenant.setCorFundo(request.getCorFundo());
        tenant.setAtivo(request.isAtivo());
        tenant.setLogo(logoNovo);
        if (alterouIdentidade) tenant.setTemaVersao(Math.incrementExact(tenant.getTemaVersao()));

        usuario.setEmail(request.getEmail());
        tenantRepository.save(tenant);
        usuarioRepository.save(usuario);
        invalidarTemaDepoisDoCommit(id);
    }

    public boolean alternarAtivo(UUID id) {
        Tenant tenant = buscarTenant(id);
        exigirNaoExcluido(tenant);
        tenant.setAtivo(!tenant.isAtivo());
        tenantRepository.save(tenant);
        invalidarTemaDepoisDoCommit(id);
        return tenant.isAtivo();
    }

    public String excluir(UUID id, String nomeConfirmacao) {
        Tenant tenant = buscarTenant(id);
        if (nomeConfirmacao == null || !tenant.getNome().equals(nomeConfirmacao.trim())) {
            throw new IllegalArgumentException("O nome digitado não corresponde ao cliente. Nenhum dado foi apagado.");
        }

        exigirNaoExcluido(tenant);
        tenant.setAtivo(false);
        tenant.setExcluidoEm(clock.instant());
        tenantRepository.save(tenant);
        invalidarTemaDepoisDoCommit(id);
        return tenant.getNome();
    }

    public void restaurar(UUID id) {
        Tenant tenant = buscarTenant(id);
        if (tenant.getExcluidoEm() == null) throw new IllegalArgumentException("Este cliente não está excluído.");
        if (!tenant.getExcluidoEm().plus(java.time.Duration.ofDays(30)).isAfter(clock.instant())) {
            throw new IllegalArgumentException("O prazo de restauração de 30 dias terminou.");
        }
        tenant.setExcluidoEm(null);
        tenant.setAtivo(true);
        tenantRepository.save(tenant);
        invalidarTemaDepoisDoCommit(id);
    }

    private void exigirNaoExcluido(Tenant tenant) {
        if (tenant.getExcluidoEm() != null)
            throw new IllegalArgumentException("Restaure o cliente antes de alterar a conta.");
    }

    public String gerarNovaSenhaTemporaria(UUID id) {
        buscarTenant(id);
        Usuario usuario = usuarioRepository.findByTenant_IdAndPerfil(id, Perfil.USER)
            .orElseThrow(() -> new IllegalStateException("Este cliente ainda não possui uma conta de acesso."));
        String senhaTemporaria = gerarSenhaTemporaria();
        usuario.setPassword(passwordEncoder.encode(senhaTemporaria));
        usuario.setTrocaSenhaObrigatoria(true);
        usuarioRepository.save(usuario);
        return senhaTemporaria;
    }

    @Transactional(readOnly = true)
    public LogoCliente buscarLogo(UUID id) {
        byte[] logo = buscarTenant(id).getLogo();
        if (logo == null || logo.length == 0) {
            throw new IllegalArgumentException("Este cliente não possui um logo válido.");
        }
        return new LogoCliente(logo, tipoImagem(logo));
    }

    public SugestaoTema sugerirTema(MultipartFile imagem) {
        if (!arquivoPresente(imagem)) throw new IllegalArgumentException("Escolha uma imagem para sugerir as cores.");
        if (imagem.getSize() > LOGO_MAX_BYTES) throw new IllegalArgumentException("A imagem deve ter no máximo 5 MB.");
        try {
            return sugerirTema(imagem.getBytes());
        } catch (IOException erro) {
            throw new IllegalArgumentException("Não foi possível analisar esta imagem.");
        }
    }

    public SugestaoTema sugerirTema(byte[] bytes) {
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("Escolha uma imagem para sugerir as cores.");
        if (bytes.length > LOGO_MAX_BYTES) throw new IllegalArgumentException("A imagem deve ter no máximo 5 MB.");
        try {
            tipoImagem(bytes);
            var bitmap = lerImagemRedimensionada(bytes, 512).imagem();
            if (bitmap == null) throw new IllegalArgumentException("Envie uma imagem PNG ou JPG/JPEG válida.");
            float melhorSaturacao = 0.18f, matiz = 0.08f;
            int passoX = Math.max(1, bitmap.getWidth() / 48), passoY = Math.max(1, bitmap.getHeight() / 48);
            for (int y = passoY / 2; y < bitmap.getHeight(); y += passoY) {
                for (int x = passoX / 2; x < bitmap.getWidth(); x += passoX) {
                    int pixel = bitmap.getRGB(x, y);
                    if (((pixel >>> 24) & 0xff) < 180) continue;
                    float[] hsb = Color.RGBtoHSB((pixel >>> 16) & 0xff, (pixel >>> 8) & 0xff, pixel & 0xff, null);
                    if (hsb[1] > melhorSaturacao && hsb[2] > 0.18f && hsb[2] < 0.92f) {
                        melhorSaturacao = hsb[1];
                        matiz = hsb[0];
                    }
                }
            }
            // Use the logo's dominant hue for a subtle near-white canvas instead
            // of forcing every generated palette onto the same beige background.
            int fundoRgb = Color.HSBtoRGB(matiz, 0.10f, 0.985f);
            String fundo = String.format(Locale.ROOT, "#%02x%02x%02x",
                    (fundoRgb >> 16) & 255, (fundoRgb >> 8) & 255, fundoRgb & 255);
            String primaria = corComContraste(matiz, 0.62f, 0.38f, fundo, 4.5);
            String destaque = corComContraste((matiz + 0.035f) % 1f, 0.48f, 0.76f, fundo, 3.0);
            return new SugestaoTema(primaria, destaque, fundo);
        } catch (IOException erro) {
            throw new IllegalArgumentException("Não foi possível analisar esta imagem.");
        }
    }

    private String corComContraste(float matiz, float saturacao, float brilho, String fundo, double minimo) {
        float b = brilho;
        for (int i = 0; i < 24; i++, b *= 0.93f) {
            int rgb = Color.HSBtoRGB(matiz, saturacao, b);
            String hex = String.format(Locale.ROOT, "#%02x%02x%02x", (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255);
            if (contraste(hex, fundo) >= minimo) return hex;
        }
        return "#492e1e";
    }

    private Tenant buscarTenant(UUID id) {
        return tenantRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("Cliente não encontrado."));
    }

    private void normalizar(ClienteAdminRequest request) {
        if (request.getNome() != null) request.setNome(request.getNome().trim());
        if (request.getSlug() != null) request.setSlug(request.getSlug().trim().toLowerCase(Locale.ROOT));
        if (request.getEmail() != null) request.setEmail(request.getEmail().trim().toLowerCase(Locale.ROOT));
        if (request.getCorPrimaria() != null) request.setCorPrimaria(request.getCorPrimaria().toLowerCase(Locale.ROOT));
        if (request.getCorDestaque() != null) request.setCorDestaque(request.getCorDestaque().toLowerCase(Locale.ROOT));
        if (request.getCorFundo() != null) request.setCorFundo(request.getCorFundo().toLowerCase(Locale.ROOT));
    }

    private void validarTema(ClienteAdminRequest request) {
        if (!corValida(request.getCorPrimaria()) || !corValida(request.getCorDestaque())
            || !corValida(request.getCorFundo())) return;
        if (contraste(request.getCorPrimaria(), request.getCorFundo()) < 4.5) {
            throw new IllegalArgumentException(
                "A cor principal e a cor de fundo precisam ter contraste de pelo menos 4,5:1 para o texto ficar legível.");
        }
        if (contraste(request.getCorDestaque(), request.getCorFundo()) < 3.0) {
            throw new IllegalArgumentException(
                "A cor de destaque e a cor de fundo precisam ter contraste de pelo menos 3:1 para os botões ficarem visíveis.");
        }
    }

    private void validarNovoSlug(String slug) {
        if (tenantRepository.existsBySlug(slug))
            throw new IllegalArgumentException("Este identificador já está em uso.");
    }

    private void validarSlugParaEdicao(String slug, Tenant atual) {
        if (!slug.equals(atual.getSlug()) && tenantRepository.existsBySlug(slug)) {
            throw new IllegalArgumentException("Este identificador já está em uso.");
        }
    }

    private void validarNovoEmail(String email) {
        if (usuarioRepository.existsByEmail(email))
            throw new IllegalArgumentException("Este e-mail já está cadastrado.");
    }

    private void validarEmailParaEdicao(String email, Usuario atual) {
        if (!email.equalsIgnoreCase(atual.getEmail()) && usuarioRepository.existsByEmailAndIdNot(email, atual.getId())) {
            throw new IllegalArgumentException("Este e-mail já está cadastrado.");
        }
    }

    private void atualizarTema(Tenant tenant, ClienteAdminRequest request) {
        tenant.setNome(request.getNome());
        tenant.setCorPrimaria(request.getCorPrimaria());
        tenant.setCorDestaque(request.getCorDestaque());
        tenant.setCorFundo(request.getCorFundo());
    }

    private boolean arquivoPresente(MultipartFile arquivo) {
        return arquivo != null && !arquivo.isEmpty();
    }

    private byte[] lerLogoPng(MultipartFile arquivo) {
        if (arquivo.getSize() > LOGO_MAX_BYTES) {
            throw new IllegalArgumentException("O logo deve ter no máximo 5 MB.");
        }
        try {
            return validarLogo(arquivo.getBytes());
        } catch (IOException ex) {
            throw new IllegalArgumentException("Não foi possível ler o arquivo do logo.");
        }
    }

    private byte[] validarLogo(byte[] bytes) {
        if (bytes.length > LOGO_MAX_BYTES) throw new IllegalArgumentException("O logo deve ter no máximo 5 MB.");
        try {
            tipoImagem(bytes);
            ImagemRedimensionada imagem = lerImagemRedimensionada(bytes, LOGO_MAX_LADO);
            if (imagem.larguraOriginal() <= LOGO_MAX_LADO && imagem.alturaOriginal() <= LOGO_MAX_LADO) return bytes;
            ByteArrayOutputStream saida = new ByteArrayOutputStream();
            if (!ImageIO.write(imagem.imagem(), "png", saida)) throw new IOException("Não foi possível redimensionar o logo.");
            byte[] resultado = saida.toByteArray();
            if (resultado.length > LOGO_MAX_BYTES) throw new IllegalArgumentException("A imagem redimensionada ainda ficou grande. Escolha outra foto.");
            return resultado;
        } catch (IOException ex) {
            throw new IllegalArgumentException("Não foi possível ler o arquivo do logo.");
        }
    }

    private record ImagemRedimensionada(BufferedImage imagem, int larguraOriginal, int alturaOriginal) {}

    private ImagemRedimensionada lerImagemRedimensionada(byte[] bytes, int ladoMaximo) throws IOException {
        try (ImageInputStream entrada = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (entrada == null) throw new IllegalArgumentException("Envie uma imagem PNG ou JPG/JPEG válida.");
            Iterator<ImageReader> leitores = ImageIO.getImageReaders(entrada);
            if (!leitores.hasNext()) throw new IllegalArgumentException("Envie uma imagem PNG ou JPG/JPEG válida.");
            ImageReader leitor = leitores.next();
            try {
                leitor.setInput(entrada, false, true);
                int largura = leitor.getWidth(0);
                int altura = leitor.getHeight(0);
                if (largura < 1 || altura < 1 || largura > IMAGEM_MAX_LADO_ORIGINAL || altura > IMAGEM_MAX_LADO_ORIGINAL) throw new IllegalArgumentException("A foto é grande demais para analisar. Escolha uma imagem menor.");
                int amostra = Math.max(1, (int) Math.ceil(Math.max(largura, altura) / (double) ladoMaximo));
                var parametros = leitor.getDefaultReadParam();
                if (amostra > 1) parametros.setSourceSubsampling(amostra, amostra, 0, 0);
                BufferedImage lida = leitor.read(0, parametros);
                int maior = Math.max(lida.getWidth(), lida.getHeight());
                if (maior <= ladoMaximo) return new ImagemRedimensionada(lida, largura, altura);
                double escala = ladoMaximo / (double) maior;
                int novaLargura = Math.max(1, (int) Math.round(lida.getWidth() * escala));
                int novaAltura = Math.max(1, (int) Math.round(lida.getHeight() * escala));
                BufferedImage reduzida = new BufferedImage(novaLargura, novaAltura, BufferedImage.TYPE_INT_ARGB);
                Graphics2D grafico = reduzida.createGraphics();
                try { grafico.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR); grafico.drawImage(lida, 0, 0, novaLargura, novaAltura, null); }
                finally { grafico.dispose(); }
                return new ImagemRedimensionada(reduzida, largura, altura);
            } finally {
                leitor.dispose();
            }
        }
    }

    private org.springframework.http.MediaType tipoImagem(byte[] bytes) {
        byte[] assinatura = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        if (bytes.length >= assinatura.length) {
            boolean png = true;
            for (int i = 0; i < assinatura.length; i++) png &= bytes[i] == assinatura[i];
            if (png) return org.springframework.http.MediaType.IMAGE_PNG;
        }
        if (bytes.length >= 3 && bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xD8
            && bytes[2] == (byte) 0xFF) {
            return org.springframework.http.MediaType.IMAGE_JPEG;
        }
        throw new IllegalArgumentException("Envie uma imagem PNG ou JPG/JPEG válida.");
    }

    private boolean corValida(String cor) {
        return cor != null && cor.matches("#[0-9a-f]{6}");
    }

    private double contraste(String corA, String corB) {
        double a = luminancia(corA);
        double b = luminancia(corB);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private double luminancia(String hex) {
        double r = canalLinear(Integer.parseInt(hex.substring(1, 3), 16));
        double g = canalLinear(Integer.parseInt(hex.substring(3, 5), 16));
        double b = canalLinear(Integer.parseInt(hex.substring(5, 7), 16));
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private double canalLinear(int valor) {
        double canal = valor / 255.0;
        return canal <= 0.04045 ? canal / 12.92 : Math.pow((canal + 0.055) / 1.055, 2.4);
    }

    private String gerarSenhaTemporaria() {
        final String alfabeto = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        StringBuilder senha = new StringBuilder(14);
        for (int i = 0; i < 12; i++) {
            if (i == 4 || i == 8) senha.append('-');
            senha.append(alfabeto.charAt(GERADOR.nextInt(alfabeto.length())));
        }
        return senha.toString();
    }

    private boolean mesmo(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private void invalidarTemaDepoisDoCommit(UUID tenantId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            tenantTemaCache.invalidar(tenantId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                tenantTemaCache.invalidar(tenantId);
            }
        });
    }

    public record ClienteCriado(UUID tenantId, String emailAcesso, String senhaTemporaria) {
    }

    public record SugestaoTema(String corPrimaria, String corDestaque, String corFundo) {}

    public record LogoCliente(byte[] bytes, org.springframework.http.MediaType tipo) {
    }
}
