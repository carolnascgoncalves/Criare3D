# Cost3D — Análise da loja

Backend Spring Boot. O aplicativo irmão fica em ../cost3d-app.

## Planejamento

A fonte é o [planejamento completo](docs/Cost3D-Analise-da-loja-planejamento.docx), preservado no repositório do backend. Leia o documento para entender o contexto. Use as decisões da seção 15.2, a ordem da seção 15.8 e os primeiros passos da seção 15.10. Ao abrir somente o app em outra máquina, consulte a pasta docs do repositório Criare3D.

## Ordem de execução

1. Decidir e conferir os dados, incluindo três contas manuais guardadas como testes.
2. Implementar a base no backend e o interruptor no admin.
3. Entregar o fluxo completo da primeira regra de preço, da sugestão até o simulador.
4. Fazer a revisão interna das sugestões e contas da loja piloto.
5. Implementar lucro por hora, estoque parado e acabamento do fluxo.
6. Acompanhar o piloto com o lojista.
7. Ajustar com base no uso observado.
8. Ampliar as regras, uma por vez.
9. Adicionar o resumo por IA com validação e texto de reserva.
10. Fazer o lançamento gradual e acompanhar os resultados.

## Como manter o repasse

A primeira ação de trabalho em cada retomada é ler e atualizar o contexto nos dois AGENTS.md, antes de alterar código. Ao retomar, leia **Contexto atual** e confira o trabalho existente nos dois repositórios. Ao concluir uma etapa e iniciar a seguinte, sobrescreva todo o bloco de contexto nos dois AGENTS.md. Mantenha apenas a etapa atual, a próxima, o que já está verificado e a primeira ação pendente. Registre caminhos de arquivos, testes e bloqueios relevantes para que outra conta consiga continuar. A conclusão do último passo deve indicar que o planejamento foi encerrado.

Ao final de cada etapa ou pedido concluido, você deve mandar um passo a passo do que testar e uma ideia de commit
## Contexto atual

Etapa 6 — preparação do piloto com a loja @teste. A próxima é a etapa 7 — ajustes a partir do uso. A etapa 5 está implementada localmente. O período de uso pelo lojista ainda não começou nesta sessão.

- Conferência da etapa 4: exportação da @teste de 31/10 a 29/11/2026 e meta de 25,5%. Foram 61 registros no arquivo, 48 com unidades ativas, 46 com custo conhecido. Destes, 18 usam valores estimados. A conferência independente e a consulta PostgreSQL encontraram seis grupos de peça/canal abaixo da meta. Lucro estimado R$ 429,16, margem 18,41%. Na Shopee, Book Page Holder V3 teve margem de 5,78% em três vendas (seis unidades). Aplicando o calculador do backend às condições e aos custos médios desses seis grupos, todos alcançaram de 25,51% a 25,53% na simulação. Para o Book Page Holder V3 na Shopee: preço simulado R$ 24,47, taxas R$ 9,39, margem 25,52%. O CSV não inclui minutos de máquina nem saldos de produção.
- Etapa 5: regras de lucro por hora e estoque parado, indicadores do período e do anterior, resumo por texto-modelo, prioridades, adiar por 30 dias e desfazer. O Início usa a primeira prioridade; em Mais a loja sem acesso vê exemplo e suporte. A análise calcula lucro por hora com a fração de tempo do lote correspondente às unidades vendidas. O estoque atual desconta unidades vendidas e reservadas. O resumo por IA pertence à etapa 9.
- Verificações: consultas PostgreSQL com a exportação e casos controlados para horas e estoque, testes Java de rota/cálculo, typecheck e exportação web do Expo. Na suíte do app, 31 de 32 passaram; a falha de repetição de uma requisição após erro de rede em tests/session.test.mjs também ocorre isoladamente no HEAD anterior. A suíte de integração com Testcontainers requer Docker, bloqueado nesta sessão.
- Primeira ação do piloto: verificar no aparelho, com backend e app atualizados e o recurso habilitado só para a loja piloto, se o resumo e os preços simulados fazem sentido e se adiar/desfazer persiste após reabrir a análise. Registrar o feedback do lojista antes da etapa 7.
