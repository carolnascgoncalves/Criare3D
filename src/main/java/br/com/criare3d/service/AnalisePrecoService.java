package br.com.criare3d.service;

import br.com.criare3d.dto.CalculoRequest;
import br.com.criare3d.models.enums.PlataformaVenda;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.math.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;

@Service
public class AnalisePrecoService {
    private final NamedParameterJdbcTemplate jdbc;
    private final PrecoSugeridoService precos;
    private final String consulta;

    public AnalisePrecoService(NamedParameterJdbcTemplate jdbc, PrecoSugeridoService precos) throws IOException {
        this.jdbc = jdbc;
        this.precos = precos;
        this.consulta = new ClassPathResource("analise-vendas.sql").getContentAsString(StandardCharsets.UTF_8)
                + new ClassPathResource("analise-preco.sql").getContentAsString(StandardCharsets.UTF_8);
    }

    public record Sugestao(String chave, UUID item, String nome, PlataformaVenda canal, long vendas, long unidades,
                          String origemValores, BigDecimal precoAtual, BigDecimal lucroAtual, BigDecimal margemAtual,
                          BigDecimal custo, PrecoSugeridoService.Conta simulado) {}

    public List<Sugestao> consultar(UUID empresa, LocalDate inicio, LocalDate fim, BigDecimal meta) {
        return jdbc.query(consulta, parametros(empresa,inicio,fim,meta), (r, i) -> {
            var unidades = r.getBigDecimal("unidades");
            var receita = r.getBigDecimal("receita");
            var lucro = r.getBigDecimal("lucro");
            var custo = media(r.getBigDecimal("custo"), unidades);
            var canal = PlataformaVenda.valueOf(r.getString("canal"));
            var item = r.getObject("item", UUID.class);
            var chave = r.getString("origem") + ":" + item + ":" + canal;
            String nome = r.getString("nome");
            if ("peca".equals(r.getString("origem"))) nome = br.com.criare3d.models.CalculoHistorico.nomePecaParaExibicao(nome);
            return new Sugestao(chave, item, nome, canal, r.getLong("vendas"), unidades.longValueExact(),
                    r.getBoolean("reais") ? "reais" : r.getBoolean("algum_real") ? "mistos" : "estimados",
                    media(receita, unidades), media(lucro, unidades),
                    receita.signum()==0 ? null : lucro.movePointRight(2).divide(receita,2,RoundingMode.HALF_UP),
                    custo, precos.sugerir(custo,meta,condicoes(r,canal)));
        });
    }

    public Optional<PrecoSugeridoService.Conta> simular(UUID empresa, LocalDate inicio, LocalDate fim,
                                                        BigDecimal meta, String chave, BigDecimal preco) {
        var params = parametros(empresa,inicio,fim,meta);
        params.put("chave",chave);
        return jdbc.query("select * from (" + consulta + ") base where concat(origem, ':', item, ':', canal)=:chave",
                params, (r,i) -> precos.simular(preco,media(r.getBigDecimal("custo"),r.getBigDecimal("unidades")),
                        condicoes(r,PlataformaVenda.valueOf(r.getString("canal"))))).stream().findFirst();
    }

    private Map<String,Object> parametros(UUID empresa, LocalDate inicio, LocalDate fim, BigDecimal meta) {
        return new HashMap<>(Map.of("empresa",empresa,"inicio",inicio.atStartOfDay(),
                "fim",fim.plusDays(1).atStartOfDay(),"meta",meta));
    }

    private BigDecimal media(BigDecimal total, BigDecimal unidades) {
        return total.divide(unidades,8,RoundingMode.HALF_UP);
    }

    private PrecoSugeridoService.Condicoes condicoes(ResultSet r, PlataformaVenda canal) throws SQLException {
        var e = new CalculoRequest();
        e.setTipoAnuncio(r.getString("tipo_anuncio_hist"));
        e.setPercentualComissaoPlataforma(r.getBigDecimal("percentual_comissao_hist"));
        e.setCustoAdicionalPlataforma(r.getBigDecimal("custo_adicional_plataforma_hist"));
        e.setPercentualImposto(r.getBigDecimal("percentual_imposto_hist"));
        e.setFreteVendedor(r.getBigDecimal("frete_vendedor_hist"));
        e.setPercentualAfiliado(r.getBigDecimal("percentual_afiliado_hist"));
        e.setTipoPessoaShopee(r.getString("tipo_pessoa_shopee_hist"));
        e.setMais450PedidosShopee(r.getBoolean("mais450_pedidos_shopee_hist"));
        e.setFreteGratisTikTok(r.getBoolean("frete_gratis_tik_tok_hist"));
        e.setIsencaoComissaoTikTok(r.getBoolean("isencao_comissao_tik_tok_hist"));
        e.setFaixaPesoPacote(r.getString("faixa_peso_pacote_hist"));
        boolean avancado = r.getBoolean("formulario_avancado_hist");
        if (canal == PlataformaVenda.MERCADO_LIVRE && !avancado && e.getFaixaPesoPacote()==null && e.getFreteVendedor()!=null) {
            e.setFreteMercadoLivreManualNecessario(true);
            e.setFreteMercadoLivreManual(e.getFreteVendedor());
        }
        return new PrecoSugeridoService.Condicoes(e,avancado,canal);
    }
}
