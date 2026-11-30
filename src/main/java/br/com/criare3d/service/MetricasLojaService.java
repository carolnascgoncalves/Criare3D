package br.com.criare3d.service;

import lombok.RequiredArgsConstructor;
import br.com.criare3d.models.Configuracao;
import br.com.criare3d.repository.ConfiguracaoRepository;
import java.math.BigDecimal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MetricasLojaService {
    private final JdbcTemplate jdbc;
    private final ConfiguracaoRepository configuracoes;

    public record Meta(BigDecimal percentual, boolean padrao) {}

    public Meta meta(UUID empresa) {
        return configuracoes.findFirstByTenantId(empresa)
                .map(Configuracao::getMargemMetaPercentual)
                .map(valor -> new Meta(valor, false))
                .orElseGet(() -> new Meta(BigDecimal.valueOf(30), true));
    }

    public long contarRegistrosDeVenda(UUID empresa, LocalDate inicio, LocalDate fim) {
        var de = inicio.atStartOfDay();
        var ate = fim.plusDays(1).atStartOfDay();
        return jdbc.queryForObject("""
                SELECT
                  (SELECT count(*) FROM venda_calculo
                    WHERE tenant_id = ? AND data_venda >= ? AND data_venda < ?
                      AND unidades > unidades_canceladas)
                  +
                  (SELECT count(*) FROM venda_produto_loja
                    WHERE tenant_id = ? AND data_venda >= ? AND data_venda < ?
                      AND quantidade > canceladas)
                """, Long.class, empresa, de, ate, empresa, de, ate);
    }
}
