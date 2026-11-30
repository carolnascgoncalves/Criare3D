package br.com.criare3d.api;

import br.com.criare3d.models.enums.Perfil;
import br.com.criare3d.security.UsuarioPrincipal;
import br.com.criare3d.service.AdminConsoleService;
import br.com.criare3d.service.MetricasLojaService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.*;
import java.util.*;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ApiAnaliseLojaTest {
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
        var mvc = MockMvcBuilders.standaloneSetup(new ApiAnaliseLojaController(console, metricas, clock, mock(br.com.criare3d.service.AnalisePrecoService.class)))
                .setControllerAdvice(new ApiProblemas())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
        var rota = "/api/v1/tenant/analise";
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(usuario, null, Collections.emptyList()));
        try {
            mvc.perform(get(rota)).andExpect(status().isForbidden());
            verifyNoInteractions(metricas);
            when(acesso.recursos()).thenReturn(Map.of("analise-loja", true));
            mvc.perform(get(rota).param("periodo", "31d")).andExpect(status().isBadRequest());
            mvc.perform(get(rota).param("tenantId", UUID.randomUUID().toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.periodo.codigo").value("30d"))
                    .andExpect(jsonPath("$.sugestoes").isEmpty());
            verify(metricas).contarRegistrosDeVenda(empresa, LocalDate.parse("2026-10-31"), LocalDate.parse("2026-11-29"));
            verify(metricas).contarRegistrosDeVenda(empresa, LocalDate.parse("2026-10-01"), LocalDate.parse("2026-10-30"));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
