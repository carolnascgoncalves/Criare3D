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

## Contexto atual

Estou na validação final da etapa 2 — Base da Análise da loja. A próxima é a etapa 3 — Primeira sugestão de preço, com acesso ao simulador.

- A primeira ação em cada retomada é atualizar este contexto nos dois repositórios antes de alterar o código. Ao mudar de etapa, substituir o bloco inteiro em ambos.
- A etapa 1 está coberta por AnaliseLojaContasReferenciaTest e TarifasPlataformaTest. Para a etapa 3, considerar unidades ativas, custo histórico unitário e rateio dos adicionais do lote. Normalizar canal direto (NENHUMA ou nulo) e excluir da regra os custos desconhecidos.
- Etapa 2 implementada. O recurso analise-loja começa desligado e tem interruptor no admin. A V59 acrescenta a meta por loja e a tabela analise_insight. Configurações → Preço e lucro permite editar a meta de margem. A análise usa 30% quando a meta está vazia; clientes antigos que omitem a meta preservam o valor salvo.
- ApiAnaliseLojaController e MetricasLojaService atendem GET /api/v1/tenant/analise. A empresa vem do login. Os períodos de 7, 30 e 90 dias terminam ontem em São Paulo. A base conta registros de venda com unidades ativas no período e no anterior. A lista de sugestões ainda é vazia conforme a seção 15.8.
- Verificado em 30/11/2026: 10 testes de rota, configuração e cálculo passaram; o typecheck do Expo passou. A V59 executou em PostgreSQL temporário com tabelas-base mínimas. ApiAnaliseLojaTest confirmou HTTP 200, 400 e 403 com serviços simulados.
- Primeira pendência: executar AnaliseLojaBaseTest em PostgreSQL via Testcontainers para confirmar o isolamento entre duas lojas com registros reais de teste. Neste ambiente o Docker e a conexão JDBC local foram bloqueados. Falta também conferir a gravação e a reabertura da meta e do interruptor na interface. Depois iniciar a regra de preço usando o mesmo calculador de tarifas do app.
