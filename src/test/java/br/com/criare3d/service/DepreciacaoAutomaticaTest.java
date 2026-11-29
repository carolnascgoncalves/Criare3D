package br.com.criare3d.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class DepreciacaoAutomaticaTest {
    @Test
    void taxaEValorDeCompraDivididoPelasHorasPrevistas() {
        var taxa = DepreciacaoAutomatica.taxaPorHora(new BigDecimal("2180"), new BigDecimal("3000"));
        assertThat(taxa).hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("0.72666667"));
        assertThat(DepreciacaoAutomatica.taxaPorHora(new BigDecimal("3000"), new BigDecimal("3000")))
            .hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("1"));
    }

    @Test
    void semDadosSuficientesNaoInventaTaxa() {
        assertThat(DepreciacaoAutomatica.taxaPorHora(null, new BigDecimal("3000"))).isEmpty();
        assertThat(DepreciacaoAutomatica.taxaPorHora(new BigDecimal("2000"), null)).isEmpty();
        assertThat(DepreciacaoAutomatica.taxaPorHora(new BigDecimal("2000"), BigDecimal.ZERO)).isEmpty();
        assertThat(DepreciacaoAutomatica.taxaPorHora(new BigDecimal("-1"), new BigDecimal("3000"))).isEmpty();
    }

    @Test
    void valorZeroGeraTaxaZeroParaImpressoraJaPaga() {
        assertThat(DepreciacaoAutomatica.taxaPorHora(BigDecimal.ZERO, new BigDecimal("3000")))
            .hasValueSatisfying(v -> assertThat(v).isEqualByComparingTo("0"));
    }

    @Test
    void soRecalculaQuandoOClienteNaoDefiniuATaxa() {
        assertThat(DepreciacaoAutomatica.deveCalcular(false, null)).isTrue();
        assertThat(DepreciacaoAutomatica.deveCalcular(null, "")).isTrue();
        assertThat(DepreciacaoAutomatica.deveCalcular(false, "AUTOMATICA")).isTrue();
        assertThat(DepreciacaoAutomatica.deveCalcular(true, "Manual")).isFalse();
        assertThat(DepreciacaoAutomatica.deveCalcular(false, "MANUAL")).isFalse();
        assertThat(DepreciacaoAutomatica.deveCalcular(false, "MERCADO_LIVRE")).isFalse();
        assertThat(DepreciacaoAutomatica.deveCalcular(false, "MERCADO_LIVRE_RESERVA")).isFalse();
    }
}
