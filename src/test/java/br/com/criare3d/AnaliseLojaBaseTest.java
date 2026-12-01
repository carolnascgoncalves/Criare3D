package br.com.criare3d;

import br.com.criare3d.api.ApiAnaliseLojaController;
import br.com.criare3d.models.Tenant;
import br.com.criare3d.models.Usuario;
import br.com.criare3d.models.enums.Perfil;
import br.com.criare3d.security.UsuarioPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@org.testcontainers.junit.jupiter.Testcontainers
@ActiveProfiles("test")
@Transactional
class AnaliseLojaBaseTest {
    @org.testcontainers.junit.jupiter.Container
    @org.springframework.boot.testcontainers.service.connection.ServiceConnection
    static final org.testcontainers.postgresql.PostgreSQLContainer postgres =
            new org.testcontainers.postgresql.PostgreSQLContainer("postgres:17-alpine");

    @Autowired ApiAnaliseLojaController api;
    @Autowired JdbcTemplate jdbc;
    @Autowired java.time.Clock clock;

    @Test
    void consultaSomenteVendasDaEmpresaNosDiasFechados() throws Exception {
        var loja = criarEmpresa();
        var outra = criarEmpresa();
        var usuario = new UsuarioPrincipal(Usuario.builder().tenant(loja).perfil(Perfil.USER).build());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(usuario, null, usuario.getAuthorities()));
        try {
            var mvc = MockMvcBuilders.standaloneSetup(api)
                    .setControllerAdvice(new br.com.criare3d.api.ApiProblemas())
                    .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
            String rota = "/api/v1/tenant/analise";
            mvc.perform(get(rota)).andExpect(status().isForbidden());
            jdbc.update("insert into admin_empresa_config (tenant_id, recursos) values (?, ?::jsonb)",
                    loja.getId(), "{\"analise-loja\":true}");
            mvc.perform(get(rota).param("periodo", "8d")).andExpect(status().isBadRequest());
            mvc.perform(get(rota)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.periodo.codigo").value("30d"))
                    .andExpect(jsonPath("$.sugestoes").isEmpty());
            var hoje = LocalDate.now(clock.withZone(ZoneId.of("America/Sao_Paulo")));
            venda(loja, hoje.minusDays(7), 1);
            venda(loja, hoje.minusDays(1), 2);
            venda(loja, hoje.minusDays(8), 0);
            venda(loja, hoje, 0);
            venda(outra, hoje.minusDays(1), 0);
            var resultado = api.consultar(usuario, "7d");
            assertThat(resultado.periodo().inicio()).isEqualTo(hoje.minusDays(7));
            assertThat(resultado.periodo().fim()).isEqualTo(hoje.minusDays(1));
            assertThat(resultado.base().registrosDeVenda()).isOne();
            assertThat(resultado.base().registrosDeVendaAnteriores()).isOne();
            assertThat(resultado.meta().padrao()).isTrue();
            assertThat(resultado.meta().percentual()).isEqualByComparingTo("30");
            assertThat(resultado.sugestoes()).isEmpty();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void sugestaoDaAmazonAbreSimuladorComAsTarifasDaVenda() {
        var loja = criarEmpresa();
        var outra = criarEmpresa();
        var ontem = LocalDate.now(clock.withZone(ZoneId.of("America/Sao_Paulo"))).minusDays(1);
        var usuario = new UsuarioPrincipal(Usuario.builder().tenant(loja).perfil(Perfil.USER).build());
        var outroUsuario = new UsuarioPrincipal(Usuario.builder().tenant(outra).perfil(Perfil.USER).build());
        for (var empresa : java.util.List.of(loja, outra)) {
            jdbc.update("insert into admin_empresa_config (tenant_id, recursos) values (?, ?::jsonb)",
                    empresa.getId(), "{\"analise-loja\":true}");
        }
        var lote = UUID.randomUUID();
        jdbc.update("""
                insert into calculo_historico (id,tenant_id,nome_peca_hist,nome_fil_hist,preco_rolo_hist,
                  peso_rolo_fil,qntd_fil_hist,nome_imp_hist,pot_hist,temp_hist,tarifa_hist,custo_fil_hist,
                  custo_energia_hist,nome_emb_hist,custo_emb_hist,custo_total_hist,markup_hist,preco_sug_hist,
                  data_hist,plataforma_venda_hist,percentual_comissao_hist,formulario_avancado_hist)
                values (?,?,'Suporte','PLA',100,1000,100,'Teste',100,60,1,20,5,'Sem',0,25,30,38,?,
                   'AMAZON',9,true)
                """, lote,loja.getId(),ontem.atStartOfDay());
        // O lucro gravado inclui R$ 2,40 de adicionais por unidade além dos R$ 25 do lote.
        for (int i=0; i<3; i++) {
            jdbc.update("""
                    insert into venda_calculo(id,tenant_id,calculo_id,unidades,unidades_canceladas,
                      preco_unitario,taxas_unitarias,lucro_unitario,valores_reais,data_venda)
                    values (?,?,?,5,1,38,3.42,7.18,true,?)
                    """, UUID.randomUUID(),loja.getId(),lote,ontem.atStartOfDay());
            // Com a nova regra, a sugestão aparece já na 1ª venda (margem 18.89% < meta 30%)
            var sugestoes = api.consultar(usuario,"7d").sugestoes();
            assertThat(sugestoes).hasSize(1);
            assertThat(sugestoes.getFirst().vendas()).isEqualTo(i + 1);
        }
        var itens = api.consultar(usuario,"7d").sugestoes();
        assertThat(itens).hasSize(1);
        var item = itens.getFirst();
        assertThat(item.unidades()).isEqualTo(12);
        assertThat(item.custo()).isEqualByComparingTo("27.40");
        assertThat(item.simulado().preco()).isEqualByComparingTo("44.92");
        assertThat(item.simulado().lucro()).isEqualByComparingTo("13.48");
        var simulado = api.simular(usuario,"7d",item.chave(),new java.math.BigDecimal("50"));
        assertThat(simulado.lucro()).isEqualByComparingTo("18.10");
        assertThat(api.consultar(outroUsuario,"7d").sugestoes()).isEmpty();
        assertThatThrownBy(() -> api.simular(outroUsuario,"7d",item.chave(),java.math.BigDecimal.TEN))
                .isInstanceOf(br.com.criare3d.exception.RegraNegocioException.class);
        api.adiar(usuario,item.chave(),"7d");
        api.adiar(usuario,item.chave(),"7d");
        api.desfazer(outroUsuario,item.chave());
        assertThat(api.consultar(usuario,"30d").sugestoes()).isEmpty();
        api.desfazer(usuario,item.chave());
        assertThat(api.consultar(usuario,"7d").sugestoes()).hasSize(1);
    }
    @Autowired br.com.criare3d.service.AnaliseOperacaoService operacoes;

    @Test
    void lucroPorHoraRateiaMinutosDoLoteEAvaliaSomenteVendasAtivas() {
        var loja = criarEmpresa();
        var dia = LocalDate.of(2026,11,20);
        for (int i = 0; i < 3; i++) {
            var lote = loteProduzido(loja, "Peça " + i, dia, i == 0 ? 1200 : 600);
            for (int registro = 0; registro < 3; registro++) {
                jdbc.update("""
                        insert into venda_calculo(id,tenant_id,calculo_id,unidades,unidades_canceladas,
                          preco_unitario,lucro_unitario,valores_reais,data_venda)
                        values (?,?,?,2,1,30,?,true,?)
                        """,UUID.randomUUID(),loja.getId(),lote,i == 0 ? 1 : 12,dia.atStartOfDay());
            }
        }
        var horas = operacoes.consultar(loja.getId(),dia,dia).horas();
        assertThat(horas).singleElement().satisfies(peca -> {
            assertThat(peca.nome()).isEqualTo("Peça 0");
            assertThat(peca.registros()).isEqualTo(3);
            assertThat(peca.horas()).isEqualByComparingTo("6");
            assertThat(peca.lucroHora()).isEqualByComparingTo("0.5");
            assertThat(peca.participacao()).isEqualByComparingTo("50");
        });
    }

    @Test
    void estoqueParadoConsideraSomenteSaldoDaLojaProduzidoHaMaisDeTrintaDias() {
        var loja = criarEmpresa();
        var hoje = LocalDate.of(2026,11,30);
        var antigo = loteProduzido(loja,"Antiga",hoje.minusDays(31),600);
        jdbc.update("update calculo_historico set unidades_vendidas_hist=4 where id=?",antigo);
        loteProduzido(loja,"Recente",hoje.minusDays(30),600);
        loteProduzido(criarEmpresa(),"Outra loja",hoje.minusDays(45),600);
        var estoque = operacoes.consultar(loja.getId(),hoje.minusDays(7),hoje.minusDays(1)).estoque();
        assertThat(estoque).singleElement().satisfies(peca -> {
            assertThat(peca.nome()).isEqualTo("Antiga");
            assertThat(peca.unidades()).isEqualTo(6);
            assertThat(peca.valor()).isEqualByComparingTo("60");
        });
    }

    private UUID loteProduzido(Tenant loja, String nome, LocalDate dia, int minutos) {
        var id = UUID.randomUUID();
        jdbc.update("""
                insert into calculo_historico(id,tenant_id,nome_peca_hist,nome_fil_hist,preco_rolo_hist,
                  peso_rolo_fil,qntd_fil_hist,nome_imp_hist,pot_hist,temp_hist,tarifa_hist,custo_fil_hist,
                  custo_energia_hist,nome_emb_hist,custo_emb_hist,custo_total_hist,markup_hist,preco_sug_hist,
                  data_hist,produzido_hist,data_producao_hist,unidades_hist,minutos_maquina_lote_hist)
                values(?,?,?,'PLA',100,1000,100,'Teste',100,60,1,8,2,'Sem',0,10,30,13,?,true,?,10,?)
                """,id,loja.getId(),nome,dia.atStartOfDay(),dia.atStartOfDay(),minutos);
        return id;
    }

    private Tenant criarEmpresa() {
        var tenant = new Tenant();
        tenant.setId(UUID.randomUUID());
        jdbc.update("""
                insert into tenant (id,nome,slug,cor_primaria,cor_destaque,cor_fundo)
                values (?, 'Teste', ?, '#8D1B2C', '#E9B8AD', '#F7F2EC')
                """, tenant.getId(), tenant.getId().toString());
        return tenant;
    }

    private void venda(Tenant loja, LocalDate dia, int canceladas) {
        var produto = UUID.randomUUID();
        jdbc.update("insert into produto_loja (id,tenant_id,nome,preco) values (?,?,'Exemplo',10)",
                produto, loja.getId());
        jdbc.update("""
                insert into venda_produto_loja
                 (id,tenant_id,produto_id,nome_produto,quantidade,canceladas,preco_unitario,data_venda)
                 values (?,?,?,'Exemplo',2,?,10,?)
                """, UUID.randomUUID(), loja.getId(), produto, canceladas, dia.atStartOfDay());
    }
}
