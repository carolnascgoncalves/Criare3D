package br.com.criare3d.service;

import br.com.criare3d.dto.ClienteAdminResumo;
import br.com.criare3d.repository.TenantRepository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.*;

@Service
@Transactional
public class AdminConsoleService {
    private static final Set<String> RECURSOS = Set.of("orcamentos", "planejamento", "dashboard", "dashboard-personalizado", "analise-loja", "frete", "custos-extras", "movimentacoes");
    private static final Map<String, Boolean> RECURSOS_PADRAO = Map.of("orcamentos", true, "planejamento", true, "dashboard", true, "dashboard-personalizado", false, "analise-loja", false, "frete", true, "custos-extras", true, "movimentacoes", true);
    private static final Set<String> ABAS = Set.of("resumo", "vendas", "producao", "estoque", "financeiro");
    private static final Set<String> WIDGETS_COM_PALETA_FILAMENTO = Set.of("plataformas", "taxas-plataforma", "estoque-filamentos", "filamentos-minimo", "previsao-estoque", "consumo-filamento");
    private static final Set<String> FORMATOS = Set.of("pizza", "funil", "barra-horizontal", "barra-vertical", "ranking", "ranking-destaque", "blocos", "linha", "padrao", "destaque", "compacto", "faixa", "tendencia", "anel", "lista", "barras-saldo");
    /**
     * Cada bloco declara o TIPO do seu dado e os formatos vêm do tipo (espelha widgetCatalog no app).
     * Assim, qualquer formato oferecido para um tipo funciona para todos os blocos desse tipo.
     */
    private static final Map<String, List<String>> FORMATOS_POR_TIPO_DE_DADO = Map.of(
            "partes", List.of("pizza", "barra-horizontal", "barra-vertical", "ranking", "ranking-destaque", "blocos"),
            "ranking", List.of("ranking", "ranking-destaque", "barra-horizontal", "barra-vertical"),
            "serie", List.of("barra-vertical", "linha"),
            "etapas", List.of("funil", "barra-horizontal", "barra-vertical"),
            "custo", List.of("anel", "barra-horizontal"),
            "lista-clientes", List.of("lista"),
            "fila", List.of("ranking-destaque"),
            "estoque", List.of("anel", "lista", "barras-saldo"),
            "indicador", List.of("padrao", "destaque", "faixa", "tendencia", "compacto"));
    private static final Map<String, String> TIPO_DE_DADO_DO_BLOCO = Map.ofEntries(
            Map.entry("plataformas", "partes"), Map.entry("categorias", "partes"), Map.entry("taxas-plataforma", "partes"),
            Map.entry("consumo-filamento", "partes"), Map.entry("receber-vencimento", "partes"), Map.entry("composicao-custos", "partes"),
            Map.entry("top-pecas-vendidas", "ranking"), Map.entry("top-pecas-lucrativas", "ranking"), Map.entry("top-clientes", "ranking"),
            Map.entry("clientes-inativos", "lista-clientes"), Map.entry("utilizacao-impressoras", "ranking"), Map.entry("pecas-paradas", "ranking"),
            Map.entry("custos-extras", "custo"), Map.entry("fila-producao", "fila"), Map.entry("previsao-estoque", "ranking"), Map.entry("filamentos-minimo", "ranking"),
            Map.entry("estoque-filamentos", "estoque"),
            Map.entry("embalagens-acabando", "ranking"), Map.entry("itens-repor", "ranking"),
            Map.entry("lucro-diario", "serie"), Map.entry("vendas-mensais", "serie"),
            Map.entry("producao-fluxo", "etapas"), Map.entry("funil-orcamentos", "etapas"),
            Map.entry("ticket-medio", "indicador"), Map.entry("margem-media", "indicador"), Map.entry("lucro-hora", "indicador"),
            Map.entry("pedidos-abertos", "indicador"), Map.entry("pecas-estoque", "indicador"), Map.entry("custo-energia", "indicador"),
            Map.entry("prazo-entrega", "indicador"), Map.entry("falhas-desperdicio", "indicador"));
    private static final Map<String, Set<String>> ABAS_POR_WIDGET = Map.ofEntries(
            Map.entry("kpis", Set.of("resumo")), Map.entry("lucro-dia", Set.of("resumo")), Map.entry("alertas", Set.of("resumo")),
            Map.entry("plataformas", Set.of("resumo", "vendas")), Map.entry("categorias", Set.of("vendas")), Map.entry("custos-extras", Set.of("financeiro", "vendas")),
            Map.entry("producao-fluxo", Set.of("producao")), Map.entry("producao-ritmo", Set.of("producao")), Map.entry("estoque-filamentos", Set.of("estoque", "producao")),
            Map.entry("lucro-diario", Set.of("resumo", "vendas", "financeiro")), Map.entry("ticket-medio", Set.of("resumo")), Map.entry("margem-media", Set.of("resumo")),
            Map.entry("lucro-hora", Set.of("resumo")), Map.entry("pedidos-abertos", Set.of("resumo")), Map.entry("pecas-estoque", Set.of("resumo", "estoque")),
            Map.entry("custo-energia", Set.of("resumo", "financeiro")), Map.entry("top-pecas-vendidas", Set.of("vendas")), Map.entry("top-pecas-lucrativas", Set.of("vendas")),
            Map.entry("top-clientes", Set.of("vendas")), Map.entry("clientes-inativos", Set.of("vendas")), Map.entry("vendas-mensais", Set.of("vendas")),
            Map.entry("taxas-plataforma", Set.of("vendas", "financeiro")), Map.entry("funil-orcamentos", Set.of("vendas")), Map.entry("prazo-entrega", Set.of("vendas")),
            Map.entry("utilizacao-impressoras", Set.of("producao")), Map.entry("falhas-desperdicio", Set.of("producao")), Map.entry("pecas-paradas", Set.of("producao")),
            Map.entry("fila-producao", Set.of("producao")), Map.entry("consumo-filamento", Set.of("producao")), Map.entry("previsao-estoque", Set.of("estoque")),
            Map.entry("filamentos-minimo", Set.of("estoque")), Map.entry("embalagens-acabando", Set.of("estoque")), Map.entry("itens-repor", Set.of("estoque")),
            Map.entry("receber-vencimento", Set.of("financeiro")), Map.entry("composicao-custos", Set.of("financeiro")));
    private static final Map<String, Set<String>> ABAS_POR_DADO_PERSONALIZADO = Map.of(
            "plataformas", Set.of("resumo", "vendas"), "categorias", Set.of("vendas"), "producao", Set.of("producao"),
            "lucro-diario", Set.of("resumo", "vendas", "financeiro"), "estoque-filamentos", Set.of("estoque", "producao"),
            "custos-extras", Set.of("financeiro", "vendas"));
    private static final Set<String> DADOS_DASHBOARD = Set.of("plataformas", "categorias", "producao", "lucro-diario", "estoque-filamentos", "custos-extras");
    private static final Set<String> TIPOS_WIDGET = Set.of("kpis", "lucro-dia", "alertas", "plataformas", "categorias", "custos-extras", "producao-fluxo", "producao-ritmo", "estoque-filamentos", "lucro-diario", "ticket-medio", "margem-media", "lucro-hora", "pedidos-abertos", "pecas-estoque", "custo-energia", "top-pecas-vendidas", "top-pecas-lucrativas", "top-clientes", "clientes-inativos", "vendas-mensais", "taxas-plataforma", "funil-orcamentos", "prazo-entrega", "utilizacao-impressoras", "falhas-desperdicio", "pecas-paradas", "fila-producao", "consumo-filamento", "previsao-estoque", "filamentos-minimo", "embalagens-acabando", "itens-repor", "receber-vencimento", "composicao-custos");
    private final JdbcTemplate jdbc;
    private final TenantRepository tenants;
    private final JsonMapper json = JsonMapper.builder().build();
    private final Clock clock;

    public AdminConsoleService(JdbcTemplate jdbc, TenantRepository tenants, Clock clock) {
        this.jdbc = jdbc;
        this.tenants = tenants;
        this.clock = clock;
    }

    public void registrar(UUID tenantId, UUID atorId, String tipo, String titulo, String detalhes) {
        jdbc.update("""
                INSERT INTO admin_evento (id, tenant_id, ator_id, tipo, titulo, detalhes, criado_em)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), tenantId, atorId, tipo, titulo, detalhes,
                Timestamp.from(clock.instant()));
    }

    @Transactional(readOnly = true)
    public List<Evento> atividade(UUID tenantId, String tipo, int limite) {
        String sql = """
                SELECT e.id, e.tenant_id, t.nome AS empresa, e.ator_id, u.email AS ator,
                       e.tipo, e.titulo, e.detalhes, e.criado_em
                FROM admin_evento e
                LEFT JOIN tenant t ON t.id = e.tenant_id
                LEFT JOIN usuario u ON u.id = e.ator_id
                WHERE (CAST(? AS UUID) IS NULL OR e.tenant_id = ?)
                  AND (CAST(? AS VARCHAR) IS NULL OR e.tipo = ?)
                ORDER BY e.criado_em DESC
                LIMIT ?
                """;
        return jdbc.query(sql, this::evento, tenantId, tenantId, tipo, tipo, Math.max(1, Math.min(300, limite)));
    }

    public ConfiguracaoEmpresa configuracao(UUID tenantId) {
        return jdbc.query("""
                SELECT notas, etiquetas::text, recursos::text, dashboard::text
                FROM admin_empresa_config WHERE tenant_id = ?
                """, rs -> rs.next()
                ? new ConfiguracaoEmpresa(rs.getString(1),
                    valorOu(lerJson(rs.getString(2), new TypeReference<List<String>>() {}), List.of()),
                    recursosNormalizados(lerJson(rs.getString(3), new TypeReference<Map<String, Boolean>>() {})),
                    normalizarDashboard(lerJson(rs.getString(4), new TypeReference<Dashboard>() {})))
                : ConfiguracaoEmpresa.padrao(), tenantId);
    }

    public ConfiguracaoEmpresa salvarConfiguracao(UUID tenantId, UUID atorId, ConfiguracaoEmpresa entrada) {
        if (tenants.findById(tenantId).isEmpty()) throw new IllegalArgumentException("Empresa não encontrada.");
        String notas = entrada.notas() == null ? "" : entrada.notas().trim();
        if (notas.length() > 2000) throw new IllegalArgumentException("As notas podem ter até 2.000 caracteres.");
        List<String> etiquetas = entrada.etiquetas() == null ? List.of() : entrada.etiquetas().stream()
                .filter(Objects::nonNull).map(String::trim).filter(s -> !s.isBlank()).distinct().limit(12).toList();
        if (etiquetas.stream().anyMatch(tag -> tag.length() > 32))
            throw new IllegalArgumentException("Cada etiqueta pode ter até 32 caracteres.");
        Map<String, Boolean> recursos = new LinkedHashMap<>();
        if (entrada.recursos() != null) entrada.recursos().forEach((k, v) -> {
            if (RECURSOS.contains(k) && v != null) recursos.put(k, v);
        });
        RECURSOS_PADRAO.forEach(recursos::putIfAbsent);
        List<String> abas = entrada.dashboard() == null || entrada.dashboard().abas() == null
                ? List.of("resumo", "vendas", "producao", "estoque", "financeiro")
                : entrada.dashboard().abas().stream().filter(ABAS::contains).distinct().toList();
        if (abas.isEmpty()) throw new IllegalArgumentException("Mantenha pelo menos uma aba ativa na dashboard.");
        Map<String, String> formatos = new LinkedHashMap<>();
        if (entrada.dashboard() != null && entrada.dashboard().formatos() != null)
            entrada.dashboard().formatos().forEach((k, v) -> {
                if (v != null && FORMATOS.contains(v)) formatos.put(k, v);
            });
        List<Personalizacao> personalizacoes = entrada.dashboard() == null || entrada.dashboard().personalizacoes() == null
                ? List.of() : entrada.dashboard().personalizacoes().stream().filter(Objects::nonNull).limit(10)
                    .map(p -> {
                        if (p.aba() == null || !ABAS.contains(p.aba()) || p.dados() == null || !DADOS_DASHBOARD.contains(p.dados())
                                || p.formato() == null || !FORMATOS.contains(p.formato()))
                            throw new IllegalArgumentException("Confira a aba, os dados e o formato de cada visualização personalizada.");
                        if (!ABAS_POR_DADO_PERSONALIZADO.getOrDefault(p.dados(), Set.of()).contains(p.aba()))
                            throw new IllegalArgumentException("Essa visualização personalizada não combina com a aba escolhida.");
                        String titulo = p.titulo() == null ? "" : p.titulo().trim();
                        if (titulo.isBlank() || titulo.length() > 60) throw new IllegalArgumentException("O título da visualização deve ter até 60 caracteres.");
                        return new Personalizacao(p.id() == null || p.id().isBlank() ? UUID.randomUUID().toString() : p.id(), p.aba(), titulo, p.dados(), p.formato());
                    }).toList();
        List<Widget> widgets = entrada.dashboard() == null || entrada.dashboard().widgets() == null ? null
                : entrada.dashboard().widgets().stream().filter(Objects::nonNull).limit(30).map(w -> {
                    if (w.aba() == null || !ABAS.contains(w.aba()) || w.tipo() == null || !TIPOS_WIDGET.contains(w.tipo()))
                        throw new IllegalArgumentException("Confira a aba e o bloco da dashboard.");
                    if (!ABAS_POR_WIDGET.getOrDefault(w.tipo(), Set.of()).contains(w.aba()))
                        throw new IllegalArgumentException("Esse bloco não pode ficar na aba escolhida.");
                    String paletaFilamento = w.paletaFilamento();
                    if (paletaFilamento != null && (!Set.of("aplicativo", "filamento").contains(paletaFilamento)
                            || !WIDGETS_COM_PALETA_FILAMENTO.contains(w.tipo())))
                        throw new IllegalArgumentException("Escolha uma paleta válida para esse bloco.");
                    String titulo = w.titulo() == null ? "" : w.titulo().trim();
                    if (titulo.length() > 60) throw new IllegalArgumentException("O título do bloco deve ter até 60 caracteres.");
                    String formato = switch (w.tipo()) {
                        case "fila-producao" -> "ranking-destaque";
                        case "clientes-inativos" -> "lista";
                        default -> w.formato();
                    };
                    if (formato != null && !FORMATOS.contains(formato)) throw new IllegalArgumentException("Formato de visualização inválido.");
                    String tipoDeDado = TIPO_DE_DADO_DO_BLOCO.get(w.tipo());
                    List<String> formatosDoTipo = tipoDeDado == null
                            ? List.of()
                            : FORMATOS_POR_TIPO_DE_DADO.getOrDefault(tipoDeDado, List.of());
                    if (formato != null && !formatosDoTipo.contains(formato)) throw new IllegalArgumentException("Esse formato não está disponível para o bloco escolhido.");
                    List<String> metricas = w.metricas() == null ? List.of() : w.metricas().stream().filter(Set.of("receber", "vendas", "impressao", "filamento", "ticket-medio", "margem-media", "lucro-hora", "pedidos-abertos", "pecas-estoque", "custo-energia")::contains).distinct().limit(10).toList();
                    if ("kpis".equals(w.tipo()) && metricas.isEmpty()) metricas = List.of("receber", "vendas", "impressao", "filamento");
                    return new Widget(w.id() == null || w.id().isBlank() ? UUID.randomUUID().toString() : w.id(), w.aba(), w.tipo(), titulo, formato, metricas, Boolean.TRUE.equals(w.oculto()), paletaFilamento);
                }).toList();
        if (widgets != null) {
            Set<String> identificadores = new java.util.HashSet<>();
            Set<String> combinacoes = new java.util.HashSet<>();
            for (Widget widget : widgets) {
                if (!identificadores.add(widget.id())) throw new IllegalArgumentException("Há blocos repetidos na dashboard.");
                String combinacao = widget.aba() + "|" + widget.tipo() + "|" + Objects.toString(widget.formato(), "") + "|" + Objects.toString(widget.paletaFilamento(), "") + "|" + String.join(",", widget.metricas().stream().sorted().toList());
                if (!combinacoes.add(combinacao)) throw new IllegalArgumentException("Essa mesma visualização já está na aba.");
            }
        }
        Dashboard dashboard = new Dashboard(abas, formatos, personalizacoes, widgets);
        ConfiguracaoEmpresa salva = new ConfiguracaoEmpresa(notas, etiquetas, recursos, dashboard);
        jdbc.update("""
                INSERT INTO admin_empresa_config (tenant_id, notas, etiquetas, recursos, dashboard, atualizado_em)
                VALUES (?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?)
                ON CONFLICT (tenant_id) DO UPDATE SET
                  notas = EXCLUDED.notas,
                  etiquetas = EXCLUDED.etiquetas,
                  recursos = EXCLUDED.recursos,
                  dashboard = EXCLUDED.dashboard,
                  atualizado_em = EXCLUDED.atualizado_em
                """, tenantId, notas, serializar(etiquetas), serializar(recursos), serializar(dashboard),
                Timestamp.from(clock.instant()));
        registrar(tenantId, atorId, "empresa", "Configurações da empresa atualizadas",
                etiquetas.isEmpty() ? "Notas, recursos e painel" : "Etiquetas: " + String.join(", ", etiquetas));
        return salva;
    }

    public void exigirRecurso(UUID tenantId, String chave) {
        if (tenantId == null || !Boolean.TRUE.equals(configuracao(tenantId).recursos().get(chave))) {
            throw new br.com.criare3d.exception.RegraNegocioException("recurso_indisponivel",
                    "Recurso indisponível para esta empresa.", org.springframework.http.HttpStatus.FORBIDDEN);
        }
    }

    public boolean temRecurso(UUID tenantId, String chave) {
        if (tenantId == null) return false;
        return Boolean.TRUE.equals(configuracao(tenantId).recursos().get(chave));
    }

    public Dashboard salvarDashboardCliente(UUID tenantId, UUID atorId, Dashboard dashboard) {
        ConfiguracaoEmpresa atual = configuracao(tenantId);
        if (!Boolean.TRUE.equals(atual.recursos().get("dashboard-personalizado")))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "A personalização da dashboard não está liberada para esta empresa.");
        ConfiguracaoEmpresa salva = salvarConfiguracao(tenantId, atorId,
                new ConfiguracaoEmpresa(atual.notas(), atual.etiquetas(), atual.recursos(), dashboard));
        return salva.dashboard();
    }

    @Transactional(readOnly = true)
    public List<Aviso> avisosAtivos() {
        return jdbc.query("""
                SELECT id, titulo, mensagem, gravidade, inicio_em, fim_em, ativo
                FROM admin_aviso WHERE ativo = true AND inicio_em <= ?
                  AND (fim_em IS NULL OR fim_em > ?)
                ORDER BY CASE WHEN gravidade = 'urgente' THEN 0 ELSE 1 END, criado_em DESC
                """, this::aviso, Timestamp.from(clock.instant()), Timestamp.from(clock.instant()));
    }

    @Transactional(readOnly = true)
    public List<Aviso> avisosAdmin() {
        return jdbc.query("""
                SELECT id, titulo, mensagem, gravidade, inicio_em, fim_em, ativo
                FROM admin_aviso ORDER BY criado_em DESC LIMIT 100
                """, this::aviso);
    }

    public Aviso criarAviso(UUID atorId, String titulo, String mensagem, Instant fim, String gravidade) {
        if (gravidade == null) gravidade = "aviso";
        if (!java.util.Set.of("aviso", "urgente").contains(gravidade)) throw new IllegalArgumentException("Gravidade inválida.");
        String t = titulo == null ? "" : titulo.trim();
        String m = mensagem == null ? "" : mensagem.trim();
        if (t.isBlank() || t.length() > 120) throw new IllegalArgumentException("Informe um título de até 120 caracteres.");
        if (m.isBlank() || m.length() > 600) throw new IllegalArgumentException("Informe uma mensagem de até 600 caracteres.");
        Instant inicio = clock.instant();
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO admin_aviso (id, titulo, mensagem, gravidade, ativo, inicio_em, fim_em, criado_por, criado_em)
                VALUES (?, ?, ?, ?, true, ?, ?, ?, ?)
                """, id, t, m, gravidade, Timestamp.from(inicio), fim == null ? null : Timestamp.from(fim), atorId,
                Timestamp.from(inicio));
        registrar(null, atorId, "aviso", "Aviso publicado para todas as empresas", t);
        return new Aviso(id, t, m, inicio, fim, true, gravidade);
    }

    public void desativarAviso(UUID id, UUID atorId) {
        int atualizadas = jdbc.update("UPDATE admin_aviso SET ativo = false WHERE id = ? AND ativo = true", id);
        if (atualizadas > 0) registrar(null, atorId, "aviso", "Aviso desativado", id.toString());
    }

    public EmpresaSuporte iniciarSuporte(UUID tenantId, UUID atorId, String motivo) {
        ClienteAdminResumo empresa = tenants.listarClientesAdmin().stream()
                .filter(c -> tenantId.equals(c.getId())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Empresa não encontrada."));
        if (!Boolean.TRUE.equals(empresa.getAtivo()) || empresa.getExcluidoEm() != null)
            throw new IllegalArgumentException("Ative a empresa antes de abrir o modo suporte.");
        String observacao = motivo == null ? "" : motivo.trim();
        if (observacao.length() > 160) throw new IllegalArgumentException("O motivo pode ter até 160 caracteres.");
        registrar(tenantId, atorId, "suporte", "Você abriu a empresa em modo somente leitura",
                observacao.isBlank() ? "" : "Motivo: " + observacao);
        return new EmpresaSuporte(empresa.getId(), empresa.getNome(), empresa.getSlug(), empresa.getEmail(),
                empresa.getQuantidadeCalculos() == null ? 0 : empresa.getQuantidadeCalculos(), empresa.getUltimoAcesso());
    }

    private Evento evento(ResultSet rs, int row) throws SQLException {
        Timestamp criado = rs.getTimestamp("criado_em");
        return new Evento(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getString("empresa"), rs.getObject("ator_id", UUID.class), rs.getString("ator"),
                rs.getString("tipo"), rs.getString("titulo"), rs.getString("detalhes"),
                criado == null ? null : criado.toInstant());
    }

    private Aviso aviso(ResultSet rs, int row) throws SQLException {
        Timestamp inicio = rs.getTimestamp("inicio_em"), fim = rs.getTimestamp("fim_em");
        return new Aviso(rs.getObject("id", UUID.class), rs.getString("titulo"), rs.getString("mensagem"),
                inicio == null ? null : inicio.toInstant(), fim == null ? null : fim.toInstant(), rs.getBoolean("ativo"), rs.getString("gravidade"));
    }

    private <T> T lerJson(String value, TypeReference<T> type) {
        try { return json.readValue(value, type); }
        catch (Exception ignored) { return null; }
    }

    private String serializar(Object value) {
        try { return json.writeValueAsString(value); }
        catch (Exception e) { throw new IllegalArgumentException("Não foi possível salvar as configurações.", e); }
    }

    private Dashboard normalizarDashboard(Dashboard dashboard) {
        Dashboard padrao = ConfiguracaoEmpresa.padrao().dashboard();
        if (dashboard == null) return padrao;
        Map<String,String> formatos = new LinkedHashMap<>(padrao.formatos());
        if (dashboard.formatos() != null) formatos.putAll(dashboard.formatos());
        return new Dashboard(dashboard.abas() == null ? padrao.abas() : dashboard.abas(), formatos,
                dashboard.personalizacoes() == null ? List.of() : dashboard.personalizacoes(), dashboard.widgets());
    }
    private Map<String, Boolean> recursosNormalizados(Map<String, Boolean> recursos) {
        Map<String, Boolean> resultado = new LinkedHashMap<>(RECURSOS_PADRAO);
        if (recursos != null) resultado.putAll(recursos);
        return resultado;
    }
    private <T> T valorOu(T value, T fallback) { return value == null ? fallback : value; }

    public record Personalizacao(String id, String aba, String titulo, String dados, String formato) {}
    public record Widget(String id, String aba, String tipo, String titulo, String formato, List<String> metricas, Boolean oculto, String paletaFilamento) {}
    public record Dashboard(List<String> abas, Map<String, String> formatos, List<Personalizacao> personalizacoes, List<Widget> widgets) {}
    public record ConfiguracaoEmpresa(String notas, List<String> etiquetas, Map<String, Boolean> recursos, Dashboard dashboard) {
        static ConfiguracaoEmpresa padrao() {
            return new ConfiguracaoEmpresa("", List.of(), RECURSOS_PADRAO,
                    new Dashboard(List.of("resumo", "vendas", "producao", "estoque", "financeiro"), Map.of("plataformas", "pizza", "categorias", "barra-horizontal", "producao", "funil"), List.of(), null));
        }
    }
    public record Evento(UUID id, UUID tenantId, String empresa, UUID atorId, String ator,
                         String tipo, String titulo, String detalhes, Instant criadoEm) {}
    public record Aviso(UUID id, String titulo, String mensagem, Instant inicio, Instant fim, boolean ativo, String gravidade) {}
    public record EmpresaSuporte(UUID id, String nome, String slug, String email, long calculos,
                                 java.time.LocalDateTime ultimoAcesso) {}
}
