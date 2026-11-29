package br.com.criare3d.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/**
 * Regra única da depreciação da impressora: <b>valor de compra ÷ horas previstas até troca ou revenda</b>.
 * <p>
 * Exemplo: R$ 2.180 ÷ 3.000 h = R$ 0,7267 por hora. Esse valor é o que o motor de cálculo multiplica pelo
 * tempo de máquina de cada impressão (ver {@code CalculadoraProducao}).
 * <p>
 * A taxa só é recalculada quando o cliente não a definiu: sem marca de edição manual e com origem vazia ou
 * {@link #ORIGEM}. Taxas manuais e as vindas da busca de preços do Mercado Livre são preservadas.
 */
public final class DepreciacaoAutomatica {
    public static final String ORIGEM = "AUTOMATICA";

    private DepreciacaoAutomatica() {
    }

    public static Optional<BigDecimal> taxaPorHora(BigDecimal valorCompra, BigDecimal vidaUtilHoras) {
        if (valorCompra == null || vidaUtilHoras == null) return Optional.empty();
        if (valorCompra.signum() < 0 || vidaUtilHoras.signum() <= 0) return Optional.empty();
        return Optional.of(valorCompra.divide(vidaUtilHoras, 8, RoundingMode.HALF_UP));
    }

    public static boolean deveCalcular(Boolean manual, String origem) {
        if (Boolean.TRUE.equals(manual)) return false;
        return origem == null || origem.isBlank() || ORIGEM.equals(origem);
    }
}
