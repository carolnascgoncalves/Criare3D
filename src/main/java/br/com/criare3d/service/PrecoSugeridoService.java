package br.com.criare3d.service;

import br.com.criare3d.dto.CalculoRequest;
import br.com.criare3d.dto.calculo.EntradaCalculo.ConfiguracaoDados;
import br.com.criare3d.dto.calculo.EntradaCalculo.Parametros;
import br.com.criare3d.dto.calculo.EstadoCalculo;
import br.com.criare3d.models.Configuracao;
import br.com.criare3d.models.enums.PlataformaVenda;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
@RequiredArgsConstructor
public class PrecoSugeridoService {
    private final CalculoPlataformaService plataforma;
    static final BigDecimal LIMITE = new BigDecimal("99999999");
    public record Conta(BigDecimal preco, BigDecimal taxas, BigDecimal lucro, BigDecimal margem, String motivo) {}
    record Condicoes(Parametros entrada, ConfiguracaoDados configuracao, PlataformaVenda canal) {
        Condicoes(CalculoRequest entrada, boolean avancado, PlataformaVenda canal) {
            this(CalculoMapper.dados(entrada), configuracao(avancado), canal);
        }
        private static ConfiguracaoDados configuracao(boolean avancado) {
            var config = new Configuracao();
            config.setFormularioAvancado(avancado);
            return CalculoMapper.dados(config);
        }
    }

    Conta simular(BigDecimal preco, BigDecimal custo, Condicoes condicoes) {
        var estado = new EstadoCalculo();
        estado.setCustoTotal(custo);
        try {
            plataforma.calcularTaxasPrecoFixo(condicoes.entrada(), estado, preco, condicoes.configuracao(), condicoes.canal());
            var taxas = estado.getTaxasPlataforma();
            var lucro = preco.subtract(custo).subtract(taxas);
            return new Conta(preco, taxas, lucro, lucro.movePointRight(2).divide(preco, 2, RoundingMode.HALF_UP), null);
        } catch (IllegalArgumentException erro) {
            return indisponivel(erro.getMessage());
        }
    }

    Conta sugerir(BigDecimal custo, BigDecimal meta, Condicoes condicoes) {
        var disponivel = BigDecimal.ONE.subtract(meta.movePointLeft(2));
        var preco = custo.divide(disponivel, 2, RoundingMode.CEILING).max(new BigDecimal("0.01"));
        // As tarifas dependem do próprio preço. Recalcular o custo coberto pela próxima tentativa.
        for (int i = 0; i < 200 && preco.compareTo(LIMITE) <= 0; i++) {
            var conta = simular(preco, custo, condicoes);
            if (conta.motivo() != null) return conta;
            var necessario = custo.add(conta.taxas()).divide(disponivel, 2, RoundingMode.CEILING);
            if (preco.compareTo(necessario) >= 0) return conta;
            preco = necessario;
        }
        return indisponivel("Não foi encontrado um preço que alcance essa meta nas condições do canal.");
    }

    private Conta indisponivel(String motivo) {
        return new Conta(null, null, null, null, motivo);
    }
}
