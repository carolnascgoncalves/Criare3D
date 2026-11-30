package br.com.criare3d.service;

import br.com.criare3d.dto.CalculoRequest;
import br.com.criare3d.models.CalculoHistorico;
import br.com.criare3d.models.Configuracao;
import br.com.criare3d.models.enums.PlataformaVenda;
import br.com.criare3d.models.VendaCalculo;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class AnaliseLojaContasReferenciaTest {
    @Test
    void metaInviavelComComissaoDoCanalExplicaSemInventarPreco() {
        var entrada = new CalculoRequest();
        entrada.setPercentualComissaoPlataforma(new BigDecimal("9"));
        var condicoes = new PrecoSugeridoService.Condicoes(entrada, true, PlataformaVenda.AMAZON);
        var conta = new PrecoSugeridoService(new CalculoPlataformaService())
                .sugerir(new BigDecimal("27.40"), new BigDecimal("95"), condicoes);
        assertThat(conta.preco()).isNull();
        assertThat(conta.motivo()).contains("meta");
    }
    @Test
    void precoMinimoComTaxaProporcionalAntesDoArredondamentoDoCanal() {
        var custo = new BigDecimal("27.40");
        var parcelaDisponivel = BigDecimal.ONE.subtract(new BigDecimal("0.09")).subtract(new BigDecimal("0.30"));
        var entrada = new CalculoRequest();
        entrada.setPercentualComissaoPlataforma(new BigDecimal("9"));
        var config = new Configuracao();
        config.setFormularioAvancado(true);
        var resultado = new CalculoHistorico();
        resultado.setCustoTotal(custo);
        var calculador = new CalculoPlataformaService();
        calculador.calcularTaxasPrecoFixo(entrada, resultado, new BigDecimal("38"), config, PlataformaVenda.AMAZON);
        assertThat(resultado.getLucroLiquido()).isEqualByComparingTo("7.18");
        calculador.calcularTaxasPrecoFixo(entrada, resultado, new BigDecimal("44.92"), config, PlataformaVenda.AMAZON);
        assertThat(resultado.getTaxasPlataforma()).isEqualByComparingTo("4.04");
        assertThat(resultado.getLucroLiquido()).isEqualByComparingTo("13.48");
        assertThat(custo.divide(parcelaDisponivel, 2, RoundingMode.CEILING)).isEqualByComparingTo("44.92");
    }

    @Test
    void vendaParcialConsideraSomenteUnidadesAtivas() {
        var venda = new VendaCalculo();
        venda.setUnidades(4);
        venda.setUnidadesCanceladas(1);
        // Lote de dez unidades: adicional de R$ 10 rateado em R$ 1 por unidade.
        // Venda por R$ 38, desconto R$ 2, taxas R$ 3 e custo unitário de R$ 20.
        var lucroUnitario = new BigDecimal("38").subtract(new BigDecimal("2"))
            .subtract(new BigDecimal("3")).subtract(new BigDecimal("20")).subtract(BigDecimal.ONE);
        assertThat(lucroUnitario.multiply(BigDecimal.valueOf(venda.getUnidadesAtivas()))).isEqualByComparingTo("36");
        venda.setUnidadesCanceladas(4);
        assertThat(venda.getUnidadesAtivas()).isZero();
    }

    @Test
    void tarifaTikTokPorItemEntraNaContaDoLucro() {
        var preco = new BigDecimal("50");
        var taxa = new CalculoPlataformaService().calcularTaxasTikTok(preco,
            BigDecimal.ZERO, BigDecimal.ZERO, false, BigDecimal.ZERO, false);
        assertThat(taxa).isEqualByComparingTo("9");
        assertThat(preco.subtract(taxa).subtract(new BigDecimal("27.40"))).isEqualByComparingTo("13.60");
    }
}
