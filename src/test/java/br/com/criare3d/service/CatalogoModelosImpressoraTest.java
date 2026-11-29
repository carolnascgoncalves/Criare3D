package br.com.criare3d.service;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class CatalogoModelosImpressoraTest {
    private final CatalogoModelosImpressora catalogo = new CatalogoModelosImpressora();

    @Test
    void todoModeloTemMarcaPotenciaEHorasParaCalcularSemPedirNada() {
        assertThat(catalogo.listar()).isNotEmpty().allSatisfy(modelo -> {
            assertThat(modelo.marca()).isNotBlank();
            assertThat(modelo.nome()).startsWith(modelo.marca());
            assertThat(modelo.potenciaMediaPLA()).isPositive();
            assertThat(modelo.vidaUtilHoras()).isPositive();
            assertThat(modelo.potenciaConfianca()).isIn("FABRICANTE", "MEDIDA_SERIE", "ESTIMADA");
        });
    }

    @Test
    void precoDeReferenciaVemSempreComDataEFonteOuNaoVem() {
        assertThat(catalogo.listar()).allSatisfy(modelo -> {
            if (modelo.precoReferencia() == null) return;
            assertThat(modelo.precoReferencia()).isPositive();
            assertThat(modelo.precoReferenciaData()).matches("\\d{4}-\\d{2}");
            assertThat(modelo.precoReferenciaFonte()).startsWith("https://");
        });
    }

    @Test
    void nomesSaoUnicosIgnorandoMaiusculas() {
        var vistos = new HashSet<String>();
        catalogo.listar().forEach(modelo -> assertThat(vistos.add(modelo.nome().toLowerCase(Locale.ROOT))).isTrue());
    }

    @Test
    void marcasNovasEstaoDisponiveisAlemDaBambuLab() {
        assertThat(catalogo.listar()).extracting(CatalogoModelosImpressora.Modelo::marca)
            .contains("Bambu Lab", "Creality", "Elegoo", "Anycubic", "Flashforge", "Prusa");
        assertThat(catalogo.buscar("creality k1c")).isPresent();
    }
}
