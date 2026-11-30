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
