package br.com.criare3d.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.Base64;

@Service
public class SuporteService {
    private static final java.util.Set<String> CATEGORIAS = java.util.Set.of("Duvida", "Erro", "Sugestao", "Outro");
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public SuporteService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional
    public Chamado criar(UUID empresaId, UUID usuarioId, String email, NovoChamado entrada) {
        if (entrada == null || entrada.categoria() == null || !CATEGORIAS.contains(entrada.categoria()))
            throw new IllegalArgumentException("Escolha uma categoria para o pedido de suporte.");
        String descricao = entrada.descricao() == null ? "" : entrada.descricao().trim();
        if (descricao.length() < 8 || descricao.length() > 4000)
            throw new IllegalArgumentException("Descreva o que aconteceu (de 8 a 4.000 caracteres).");
        byte[] attachment = null;
        String attachmentType = null;
        if (entrada.anexoBase64() != null && !entrada.anexoBase64().isBlank()) {
            attachmentType = entrada.anexoTipo();
            if (attachmentType == null || !java.util.Set.of("image/jpeg", "image/png", "image/webp").contains(attachmentType))
                throw new IllegalArgumentException("O anexo deve ser uma imagem JPG, PNG ou WEBP.");
            if (entrada.anexoBase64().length() > 4_300_000)
                throw new IllegalArgumentException("O anexo deve ter no máximo 3 MB.");
            try { attachment = Base64.getDecoder().decode(entrada.anexoBase64()); }
            catch (IllegalArgumentException error) { throw new IllegalArgumentException("A imagem anexada está inválida."); }
        }
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                INSERT INTO suporte_chamado (id, tenant_id, usuario_id, email, categoria, descricao,
                    versao_app, plataforma, tela, anexo, anexo_tipo, status, criado_em)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'aberto', ?)
                """, id, empresaId, usuarioId, email,
                entrada.categoria(), descricao, safe(entrada.versao(), 30), safe(entrada.plataforma(), 30),
                safe(entrada.tela(), 180), attachment, attachmentType, now);
        return new Chamado(id, entrada.categoria(), "aberto", now.toInstant());
    }

    @Transactional(readOnly = true)
    public List<ChamadoAdmin> listar(int limite) {
        return jdbc.query("""
                SELECT c.id, c.tenant_id, t.nome, c.email, c.categoria, c.descricao, c.versao_app,
                    c.plataforma, c.tela, (c.anexo IS NOT NULL) AS tem_anexo, c.status, c.criado_em
                FROM suporte_chamado c JOIN tenant t ON t.id = c.tenant_id
                ORDER BY c.criado_em DESC LIMIT ?
                """, (rs, row) -> new ChamadoAdmin(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getString("nome"), rs.getString("email"), rs.getString("categoria"), rs.getString("descricao"),
                rs.getString("versao_app"), rs.getString("plataforma"), rs.getString("tela"), rs.getBoolean("tem_anexo"), rs.getString("status"),
                rs.getTimestamp("criado_em").toInstant()), Math.max(1, Math.min(300, limite)));
    }

    @Transactional(readOnly = true)
    public Anexo buscarAnexo(UUID id) {
        return jdbc.query("SELECT anexo_tipo, anexo FROM suporte_chamado WHERE id = ? AND anexo IS NOT NULL",
                rs -> rs.next() ? new Anexo(rs.getString(1), Base64.getEncoder().encodeToString(rs.getBytes(2))) : null, id);
    }

    private String safe(String value, int max) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed.substring(0, Math.min(max, trimmed.length()));
    }

    public record NovoChamado(String categoria, String descricao, String versao, String plataforma, String tela,
                              String anexoTipo, String anexoBase64) {}
    public record Chamado(UUID id, String categoria, String status, java.time.Instant criadoEm) {}
    public record ChamadoAdmin(UUID id, UUID empresaId, String empresa, String email, String categoria,
                               String descricao, String versao, String plataforma, String tela, boolean temAnexo, String status,
                               java.time.Instant criadoEm) {}
    public record Anexo(String tipo, String base64) {}
}
