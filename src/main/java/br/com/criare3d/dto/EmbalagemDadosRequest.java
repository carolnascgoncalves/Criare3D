package br.com.criare3d.dto;

import br.com.criare3d.models.Embalagem;
import jakarta.persistence.Column;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.*;

import java.math.BigDecimal;

@AllArgsConstructor
@NoArgsConstructor
@Builder
public class EmbalagemDadosRequest {
    @NotBlank(message = "O nome da embalagem é obrigatório")
    @Size(min = 2, max = 150, message = "O nome da embalagem deve ter entre 2 à 150 caracteres")
    @Column(name = "nome_emb", nullable = false, length = 150)
    private @Getter
    @Setter String nome;

    @NotNull(message = "O custo unitário da embalagem é obrigatorio")
    @Column(name = "custoUni_emb", nullable = false, precision = 10, scale = 2)
    @DecimalMin(value = "0.01", message = "O custo deve ser maior que zero.")
    private @Getter
    @Setter BigDecimal custoUnitario;

    @PositiveOrZero(message = "O estoque não pode ser negativo.")
    private @Getter @Setter Integer estoqueUnidades;

    @PositiveOrZero(message = "O mínimo não pode ser negativo.")
    private @Getter @Setter Integer estoqueMinimoUnidades;

    public static EmbalagemDadosRequest toDto(Embalagem embalagem) {
        return EmbalagemDadosRequest.builder()
            .nome(embalagem.getNome())
            .custoUnitario(embalagem.getCustoUnitario())
            .estoqueUnidades(embalagem.getEstoqueUnidades())
            .estoqueMinimoUnidades(embalagem.getEstoqueMinimoUnidades())
            .build();
    }

    public static Embalagem toEntity(EmbalagemDadosRequest dto) {
        return Embalagem.builder()
            .nome(dto.getNome())
            .custoUnitario(dto.getCustoUnitario())
            .estoqueUnidades(dto.getEstoqueUnidades())
            .estoqueMinimoUnidades(dto.getEstoqueMinimoUnidades())
            .build();
    }
}
