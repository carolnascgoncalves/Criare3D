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

Etapa 3 implementada — sugestão de preço até o simulador. Próxima etapa: 4, revisão interna das sugestões e contas da loja piloto.

- No Java, analise-preco.sql reúne vendas com unidades ativas por peça e canal. Considera o lucro unitário histórico (incluindo adicionais rateados), descontos, taxas e custos conhecidos. A regra compara a margem ponderada à meta; com menos de três vendas considera apenas vendas com prejuízo. AnalisePrecoService e PrecoSugeridoService usam CalculoPlataformaService com as condições da última venda considerada. O GET /api/v1/tenant/analise/simulacao recalcula o preço informado no período, somente para a empresa autenticada.
- No Expo, Mais → Análise da loja → Ver sugestão → Ver a conta / Simular preço. A página Calcular recebe o item, o canal e o preço; a simulação não grava alterações. Componentes em src/features/store-analysis.tsx. A entrada está disponível para lojas com o recurso ligado.
- Verificado em 30/11/2026: checagem de tipos do Expo e 11 testes Java passaram (AnaliseLojaBaseTest em PostgreSQL 17, ApiAnaliseLojaTest, AnaliseLojaContasReferenciaTest e TarifasPlataformaTest). Com 12 unidades ativas em três vendas, custo R$ 27,40, Amazon a 9% e meta de 30%, a sugestão foi R$ 44,92, com lucro de R$ 13,48. Outra empresa não consegue simular essa sugestão.
- Primeira pendência: abrir o fluxo no aparelho e comparar as primeiras sugestões com as vendas da loja piloto (etapa 4). Os testes automatizados usaram dados de teste. Após essa revisão, avançar para a etapa 5 da seção 15.8.
