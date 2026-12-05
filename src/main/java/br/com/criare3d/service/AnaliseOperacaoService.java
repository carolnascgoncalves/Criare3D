package br.com.criare3d.service;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import static br.com.criare3d.models.CalculoHistorico.nomePecaParaExibicao;

@Service
public class AnaliseOperacaoService {
    private final NamedParameterJdbcTemplate jdbc;
    private final String indicadores, horas, estoque, reposicao;

    public AnaliseOperacaoService(NamedParameterJdbcTemplate jdbc) throws IOException {
        this.jdbc = jdbc;
        String vendas = sql("vendas");
        indicadores = vendas + sql("indicadores");
        horas = vendas + sql("horas");
        estoque = sql("estoque");
        reposicao = sql("reposicao");
    }

    private static String sql(String nome) throws IOException {
        return new ClassPathResource("analise-" + nome + ".sql").getContentAsString(StandardCharsets.UTF_8);
    }

    public record Indicadores(BigDecimal lucro, BigDecimal margem, BigDecimal lucroHora, long registros, long registrosReais) {}
    public record Horas(UUID item, String nome, long registros, BigDecimal lucroHora, BigDecimal mediana,
                        BigDecimal participacao, BigDecimal horas, boolean reais) {}
    public record Estoque(UUID item, String nome, long unidades, BigDecimal valor) {}
    public record Reposicao(UUID item, String nome, long vendidas, long saldo, boolean alerta) {}
    public record Operacao(Indicadores atual, Indicadores anterior, List<Horas> horas, List<Estoque> estoque, List<Reposicao> reposicao) {}

    public Operacao consultar(UUID empresa, LocalDate inicio, LocalDate fim) {
        LocalDate ate = fim.plusDays(1);
        var periodo = parametros(empresa,inicio,ate);
        long dias = ate.toEpochDay() - inicio.toEpochDay();
        var anteriores = parametros(empresa,inicio.minusDays(dias),inicio);
        var porHora = jdbc.query(horas,periodo,(r,i) -> new Horas(r.getObject("item",UUID.class),nomePecaParaExibicao(r.getString("nome")),
                r.getLong("registros"),r.getBigDecimal("lucro_hora"),r.getBigDecimal("mediana"),r.getBigDecimal("participacao"),
                r.getBigDecimal("horas"),r.getBoolean("reais")));
        var paradas = jdbc.query(estoque,Map.of("empresa",empresa,"corte",ate.minusDays(30).atStartOfDay()),
                (r,i) -> new Estoque(r.getObject("item",UUID.class),nomePecaParaExibicao(r.getString("nome")),r.getLong("unidades"),r.getBigDecimal("valor")));
        var reposicoes = jdbc.query(reposicao,Map.of("empresa",empresa,"corte",ate.minusDays(14).atStartOfDay(),"fim",ate.atStartOfDay()),
                (r,i) -> new Reposicao(r.getObject("item",UUID.class),r.getString("nome"),r.getLong("vendidas_14d"),r.getLong("saldo_disponivel"),r.getBoolean("alerta_reposicao")));
        return new Operacao(indicadores(periodo),indicadores(anteriores),porHora,paradas,reposicoes);
    }

    private Map<String,Object> parametros(UUID empresa, LocalDate inicio, LocalDate ate) {
        return Map.of("empresa",empresa,"inicio",inicio.atStartOfDay(),"fim",ate.atStartOfDay());
    }

    public Indicadores indicadores(UUID empresa, LocalDate inicio, LocalDate fim) {
        return indicadores(parametros(empresa, inicio, fim.plusDays(1)));
    }

    private Indicadores indicadores(Map<String,Object> parametros) {
        return jdbc.queryForObject(indicadores,parametros,(r,i) -> new Indicadores(r.getBigDecimal("lucro"),
                r.getBigDecimal("margem"),r.getBigDecimal("lucro_hora"),r.getLong("registros"),r.getLong("registros_reais")));
    }

    public Set<String> adiadas(UUID empresa, LocalDate hoje) {
        return new HashSet<>(jdbc.queryForList("""
                SELECT chave_objeto FROM analise_insight WHERE tenant_id=:empresa AND regra='adiamento'
                AND adiado_ate>:hoje
                """,Map.of("empresa",empresa,"hoje",hoje),String.class));
    }

    public void adiar(UUID empresa, String chave, LocalDate ate) {
        jdbc.update("""
                INSERT INTO analise_insight(tenant_id,regra,chave_objeto,prioridade,payload,estado,adiado_ate)
                VALUES (:empresa,'adiamento',:chave,0,'{}','adiado',:ate)
                ON CONFLICT (tenant_id,regra,chave_objeto) DO UPDATE
                SET adiado_ate=EXCLUDED.adiado_ate,atualizado_em=CURRENT_TIMESTAMP
                """,Map.of("empresa",empresa,"chave",chave,"ate",ate));
    }

    public void desfazer(UUID empresa, String chave) {
        jdbc.update("DELETE FROM analise_insight WHERE tenant_id=:empresa AND regra='adiamento' AND chave_objeto=:chave",
                Map.of("empresa",empresa,"chave",chave));
    }
}
