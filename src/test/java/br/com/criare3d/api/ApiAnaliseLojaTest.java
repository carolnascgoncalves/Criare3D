package br.com.criare3d.api;

import br.com.criare3d.models.enums.Perfil;
import br.com.criare3d.security.UsuarioPrincipal;
import br.com.criare3d.service.AdminConsoleService;
import br.com.criare3d.service.MetricasLojaService;
import br.com.criare3d.service.AnaliseOperacaoService;
import br.com.criare3d.service.AnalisePrecoService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.*;
import java.util.*;
import java.math.BigDecimal;
import static org.assertj.core.api.Assertions.assertThat;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ApiAnaliseLojaTest {
    @Test
    void resumoEOrdemConsideramHorasEstoqueEAdiamentoDaLoja() {
        var empresa = UUID.randomUUID();
        var usuario = mock(UsuarioPrincipal.class);
        when(usuario.getTenantId()).thenReturn(empresa);
        var metricas = mock(MetricasLojaService.class);
        when(metricas.meta(empresa)).thenReturn(new MetricasLojaService.Meta(BigDecimal.valueOf(30),true));
        when(metricas.contarRegistrosDeVenda(eq(empresa),any(),any())).thenReturn(3L);
        var operacoes = mock(AnaliseOperacaoService.class);
        var atual = new AnaliseOperacaoService.Indicadores(BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ONE, 3, 2);
        var anterior = new AnaliseOperacaoService.Indicadores(BigDecimal.ONE, null, null, 1, 1);
        var horas = new AnaliseOperacaoService.Horas(UUID.randomUUID(),"Suporte",3, BigDecimal.ONE,
                BigDecimal.TEN,BigDecimal.valueOf(50),BigDecimal.TEN,true);
        var estoque = new AnaliseOperacaoService.Estoque(UUID.randomUUID(),"Vaso",5,BigDecimal.TEN);
        when(operacoes.consultar(eq(empresa),any(),any())).thenReturn(
                new AnaliseOperacaoService.Operacao(atual,anterior,List.of(horas),List.of(estoque)));
        var api = new ApiAnaliseLojaController(mock(AdminConsoleService.class),metricas,Clock.systemUTC(),
                mock(AnalisePrecoService.class),operacoes);
        String chave = "horas:" + horas.item();
        var resultado = api.consultar(usuario,"30d");
        assertThat(resultado.ordem()).containsExactly(chave,"estoque:" + estoque.item());
        assertThat(resultado.resumo().paragrafos()).anyMatch(p -> p.contains("acima")).last().asString().contains("Suporte");
        when(operacoes.adiadas(eq(empresa),any())).thenReturn(Set.of(chave));
        resultado = api.consultar(usuario,"7d");
        assertThat(resultado.ordem()).containsExactly("estoque:" + estoque.item());
        assertThat(resultado.resumo().paragrafos()).last().asString().contains("Vaso");
    }

    @Test
    void acessoEPeriodoUsamEmpresaDoLoginEFusoDaLoja() throws Exception {
        var empresa = UUID.randomUUID();
        var usuario = mock(UsuarioPrincipal.class);
        when(usuario.getTenantId()).thenReturn(empresa);
        when(usuario.getPerfil()).thenReturn(Perfil.USER);
        var console = mock(AdminConsoleService.class);
        doCallRealMethod().when(console).exigirRecurso(empresa, "analise-loja");
        var acesso = mock(AdminConsoleService.ConfiguracaoEmpresa.class);
        when(console.configuracao(empresa)).thenReturn(acesso);
        var metricas = mock(MetricasLojaService.class);
        when(metricas.meta(empresa)).thenReturn(new MetricasLojaService.Meta(java.math.BigDecimal.valueOf(30), true));
        var clock = Clock.fixed(Instant.parse("2026-12-01T01:00:00Z"), ZoneOffset.UTC);
        var operacoes = mock(AnaliseOperacaoService.class);
        when(operacoes.consultar(eq(empresa), any(), any())).thenReturn(
                new AnaliseOperacaoService.Operacao(new AnaliseOperacaoService.Indicadores(null,null,null,0,0),null,List.of(),List.of()));
        var precos = mock(AnalisePrecoService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new ApiAnaliseLojaController(console, metricas, clock, precos, operacoes))
                .setControllerAdvice(new ApiProblemas())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
        var rota = "/api/v1/tenant/analise";
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(usuario, null, Collections.emptyList()));
        try {
            mvc.perform(get(rota)).andExpect(status().isForbidden());
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(rota + "/chave/adiar")).andExpect(status().isForbidden());
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(rota + "/chave/adiar")).andExpect(status().isForbidden());
            verifyNoInteractions(metricas);
            verifyNoInteractions(operacoes);
            when(acesso.recursos()).thenReturn(Map.of("analise-loja", true));
            mvc.perform(get(rota).param("periodo", "31d")).andExpect(status().isBadRequest());
            mvc.perform(get(rota).param("tenantId", UUID.randomUUID().toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.periodo.codigo").value("30d"))
                    .andExpect(jsonPath("$.sugestoes").isEmpty());
            verify(metricas).contarRegistrosDeVenda(empresa, LocalDate.parse("2026-10-31"), LocalDate.parse("2026-11-29"));
            verify(metricas).contarRegistrosDeVenda(empresa, LocalDate.parse("2026-10-01"), LocalDate.parse("2026-10-30"));
            var inicio = LocalDate.parse("2026-10-31");
            var hoje = LocalDate.parse("2026-11-30");
            verify(precos).consultar(empresa, inicio, hoje, BigDecimal.valueOf(30));
            mvc.perform(get(rota + "/simulacao").param("periodo", "30d").param("chave", "teste").param("preco", "10"))
                    .andExpect(status().isNotFound());
            verify(precos).simular(empresa, inicio, hoje, BigDecimal.valueOf(30), "teste", BigDecimal.TEN);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
