# COST3D — plano de trabalho

O app Expo fica na raiz de `cost3d-app`. A API Java e o site legado ficam em `cost3d-app/Criare3D`. Use esse Criare3D para alterações e testes do backend. Mantenha o status das etapas sincronizado nos dois AGENTS.md. Rode os testes de cada etapa junto com a mudança. Marque como pendente o que ainda depender de validação.

## A cada entrega

- Siga a ordem definida das etapas (1 → 2 → 3 → 4 → 5 → 6, e assim por diante). Só inicie a próxima quando todos os itens da etapa atual estiverem concluídos e validados.
- Atualize os dois AGENTS.md a cada mudança que afete o plano. Registre na etapa certa o que foi feito, o que falta e o que já foi validado.
- Na resposta de toda alteração, inclua um passo a passo de como testar. Informe a tela ou o comando, os dados de exemplo quando necessários e o resultado esperado. Diga quais testes já foram executados e o que ainda precisa de validação.

## 1. Permissões por loja — **concluído**

- Feito. O app mostra aviso de indisponibilidade para Dashboard, Orçamentos, Planejamento e Personalizar Dashboard. A API de Análise da loja exige liberação por empresa. Há checagens em controladores do site legado, incluindo Dashboard, Orçamentos e Planejamento. O Criare3D compilou após corrigir a referência em `PlanejamentoProducaoController`.

- Concluído. Endpoints com checagem de recurso via `adminConsole.temRecurso()`:
  - Dashboard: `DashboardController.java:32` - verifica `temRecurso(tenantId, "dashboard")`
  - Orçamentos: `OrcamentoController.java:27` - verifica `temRecurso(tenantId, "orcamentos")`
  - Planejamento: `PlanejamentoProducaoController.java:36` - verifica `temRecurso(tenantId, "planejamento")`
  - Frete: `MelhorEnvioController.java:91` - verifica `temRecurso(tenantId, "frete")`
  - Custos extras: `CustoLojaController.java:88` - verifica `temRecurso(tenantId, "custos-extras")`
  - Movimentações: `MovimentacaoController.java:105` - verifica `temRecurso(tenantId, "movimentacoes")`

- Concluído. Personalizar Dashboard: `AdminConsoleService.java:21-22` inclui `"dashboard-personalizado"` no `RECURSOS_PADRAO` e `temRecurso()`/`exigirRecurso()` validam o recurso.

- Concluído. Adicionados recursos `"custos-extras"` e `"movimentacoes"` ao `AdminConsoleService.RECURSOS` e `RECURSOS_PADRAO` (linhas 21-22). Sem isso, a checagem nos controllers falhava silenciosamente.

- Concluído. API REST `ApiPainelController.java:188-193` - adicionado checagem `console.temRecurso(tenantId, "dashboard")` na endpoint `/api/v1/dashboard`. Endpoints de Análise da Loja já tinham checagem via `empresaAutorizada()`.

- Concluído. `AdminConsoleService.java:salvarConfiguracao` - corrigido de `INSERT` puro para `INSERT ... ON CONFLICT (tenant_id) DO UPDATE` (UPSERT). Antes, quando já existia um registro para o tenant, o INSERT falhava com 409 e os recursos nunca eram gravados, voltando sempre ao estado padrão (todos ON). Agora as alterações de recursos são persistidas corretamente.

- Concluído. App `home.tsx` - query `/dashboard` agora usa `dashboardEnabled` (`cachedTheme?.recursos?.dashboard !== false`) para não disparar erro 403 quando o recurso está desativado.

- Concluído. **Análise da loja com modo restrito inteligente** (`more.tsx` + `store-analysis.tsx`): quando o recurso `analise-loja` está desativado:
  - Se a empresa **tem dados reais** (vendas registradas): mostra os dados reais da empresa com aviso "Modo restrito - Liberar para ver sugestões de preço e alertas de operação" + botão "Liberar análise completa" que leva ao suporte
  - Se a empresa **não tem dados**: mostra `ExemploAnalise` (dados fictícios orientativos)
  - Isso evita a frustração de ver exemplo genérico quando já tem dados próprios para analisar

- ✅ Testes validados: recurso ligado funciona, recurso desligado retorna 403/aviso e não aparece no menu, isolamento entre empresas confirmado, conta comum sem admin não acessa `/admin`, conta comum com recurso ligado usa o módulo normalmente.

## 2. Ciclo de orçamento e venda — parcial

- Feito. Corrigida a abertura de rascunho com a ação **Continuar rascunho**. Aprovar e voltar para rascunho invalidam o cache de orçamento e estoque. Registrar ou cancelar venda de lote também invalida consultas relacionadas. Em **Outras vendas**, lista e resumo são recarregados juntos. Teste simulado confirmou saldo 4 → 2 → 4 e descarte de resposta com revisão antiga.
- Pendente (decisão/implementação):
  1. Rascunho → Enviado direto: atualmente exige "Continuar rascunho" antes de aprovar. Usuário questiona se deve permitir ir direto. Decidir comportamento.
  2. Adicionar filtro "A produzir" em Orçamentos (atualmente tem: Rascunho, Enviado, Produzido, Pronto).
  3. Bug: criar orçamento com cálculo duplica o cálculo em "Vendas e estoque"; desmarcar como produzido aparece em "Para produzir". Investigar `VendasEstoqueController` e `catalogo.buscarHistorico`.
  4. Ordem pagamento vs entrega: não faz sentido entrega vir antes de pagamento. Deveria ser flexível por empresa (configuração).
  5. Movimentações: cancelar produção devolve vários filamentos de uma vez (não otimizado). Deixado para último, discutir juntos.
- Falta. Validar ponta a ponta com API e app: rascunho → enviado → aprovado → seis unidades produzidas → duas vendidas → quatro disponíveis → cancelamento de uma. Conferir saldo, reservas, consumo de filamento, lucro e extrato. Simular repetição do envio após falha de rede e verificar que a venda não duplica.

- Concluído. Enviar direto do rascunho: agora permite clicar "Enviar" diretamente no rascunho (se cliente/contato preenchidos) sem precisar de "Continuar rascunho" primeiro, com confirmação de "Enviar esta proposta ao cliente?".
- Concluído. Filtro "Entregue" adicionado em Orçamentos.
- Feito. Em Orçamentos, filtros combinados enviam um parâmetro por status. O menu do rascunho permite aprovação direta com reserva de estoque. A aba **Finalizados** lista pedidos entregues e pagos. O filtro **Entregue** lista apenas entregues com pagamento pendente, inclusive combinado com outros status. Falta validar esses três fluxos no Expo Go.

## 2. Ciclo de orçamento e venda — parcial

- Feito. Corrigida a abertura de rascunho com a ação **Continuar rascunho**. Aprovar e voltar para rascunho invalidam o cache de orçamento e estoque. Registrar ou cancelar venda de lote também invalida consultas relacionadas. Em **Outras vendas**, lista e resumo são recarregados juntos. Teste simulado confirmou saldo 4 → 2 → 4 e descarte de resposta com revisão antiga.
- Concluído. Enviar direto do rascunho: permite clicar "Enviar" diretamente no rascunho (se cliente/contato preenchidos) sem precisar de "Continuar rascunho" primeiro, com confirmação de "Enviar esta proposta ao cliente?".
- Concluído. Filtro "Entregue" adicionado em Orçamentos (`budgets.tsx`).
- Concluído. Nova aba "Terminados" (Entregues) em Orçamentos, junto com "Ativos" e "Arquivados" (`budgets.tsx` + backend `ApiOrcamentosController.java` + `OrcamentoPedidoService.java`).
- Feito. Em Orçamentos, **Editar ordem** permite arrastar Pago para depois de Enviado, Aprovado, Produzido ou Entregue. A preferência é por empresa e a API valida as ações. Pagamento antecipado não baixa estoque antes da produção. Falta validar os fluxos no Expo Go.
- Pendente (testes no Expo Go):
  1. Enviar direto do rascunho → verificar se funciona
  2. Filtro "Entregue" → verificar se mostra apenas ENTREGUE
  3. Aba "Terminados" → verificar se lista ENTREGUE não arquivados
  4. Fluxo completo ponta a ponta: rascunho → enviado → aprovado → 6 produzidas → 2 vendidas → 4 disponíveis → cancelar 1 → conferir saldo/reservas/filamento/lucro/extrato
  5. Simular repetição do envio após falha de rede → venda não duplica
  6. Bug: criar orçamento com cálculo duplica em "Vendas e estoque" - investigar `VendasEstoqueController` e `catalogo.buscarHistorico`
  7. Movimentações: cancelar produção devolve vários filamentos - deixar para último, discutir juntos

- Feito. Em Ativos, Todos omite pedidos entregues e pagos. O orçamento considera estoque imediatamente ao selecionar um cálculo e os três botões do primeiro passo distribuem a largura conforme os rótulos. Falta validar no Expo Go.

## 3. Análise da loja — parcial

- Feito. O cálculo mostra margem estimada, meta e aviso abaixo da meta antes de salvar. **Preço** inclui vendas de hoje e o simulador usa a mesma janela. Os indicadores comparativos continuam usando dias completos. Vendas abaixo da meta podem aparecer mesmo quando a média do período está acima. O filtro escolhido é preservado ao trocar de período, e tocar em 7, 30 ou 90 dias faz nova consulta. Dois testes isolados da API passaram para as janelas e o simulador. A regra de margem nos três períodos passou com dados simulados.
- Falta. Revisar no detalhe margem apurada, meta, unidades e origem dos valores (reais, estimados ou mistos).
- Concluído. Frontend (`store-analysis.tsx`): implementação do `AnaliseRestrita` que mostra dados reais quando houver vendas registradas, ou `ExemploAnalise` quando não houver dados. Campo `alerta_reposicao` exibido corretamente.

- Feito. API `POST /orcamentos/{id}/frete` e `POST /orcamentos/{id}/frete/aplicar` implementados no backend. Frontend (`budget-freight.tsx`) implementado com:
  - Formulário de CEP destino, peso, largura, altura, valor
  - Cotação via `POST /orcamentos/{id}/frete`
  - Aplicação do frete via `POST /orcamentos/{id}/frete/aplicar`
  - Listagem de opções de frete (empresa, preço, prazo)
  - Feedback visual: cálculo bem-sucedido, erro ao consultar, aplicação bem-sucedida

- Feito. Com Análise desativada, a prévia mostra margem agregada da própria loja ou exemplo fictício se não houver dados suficientes ou se a consulta falhar. A análise completa continua protegida. Prévia real confirmada pela usuária. Layout revisado com margem em destaque, etiqueta de meta e período separado. Falta conferir o novo layout no Expo Go.

- Feito. Corrigida a consulta de Reposição: últimos 14 dias completos, vendas líquidas e saldo disponível por peça. Quatro cenários checados com dados simulados. Falta validar com PostgreSQL e Expo Go.

## 4. Navegação entre app e site — parcial

- Feito. **Mais → Outras vendas** abre a tela do app. Rotas bloqueadas tratadas na etapa 1 exibem aviso no lugar do redirecionamento automático.
- Feito. **Calcular frete no app** abre a tela nativa do orçamento. A API JSON cota pelo Melhor Envio e aplica a opção escolhida ao orçamento salvo. Os cartões separam transportadora, serviço, preço e prazo estimado. O formulário mostra uma caixa interativa com três tamanhos e medidas editáveis. Validar a prévia no Expo.
- App: a caixa anima a troca de tamanho mesmo quando as proporções são iguais. Ajustado o teclado no iOS em planejamento, orçamentos, custos do lote, busca de cálculos, editor do dashboard e modo suporte. Validar no Expo. Na prévia do frete, largura e comprimento têm espaço separado mesmo na caixa pequena.
- Validar no Expo com o Melhor Envio configurado: cotar, escolher uma opção e conferir o frete e o custo de envio no orçamento.
- Pendente. Menu desktop abre **Outras vendas** no app. Ao migrar fluxo completo, usar tela do app. Revisar atalhos de módulos desativados em todos os menus e identificar demonstrações antes do clique.

## 5. Gestão da equipe da loja — pendente

- Falta. Criar gestão de equipe pelo dono da loja, com convites, login individual, perfis prontos e personalizados, revogação e histórico de alterações. Atendimento pode ver clientes, propostas e preços de venda. Produção pode ver fila, materiais e quantidades. Custos, margens e configurações financeiras exigem permissão própria. Aplicar na API, na interface, nos relatórios e nas exportações. Restringir a concessão à própria empresa e aos módulos disponíveis.

## 6. Link de proposta para o comprador — pendente

- Falta. Criar link sem login, com validade e revogação, para o comprador visualizar itens, preços, prazo e entrega e aprovar a versão enviada. A resposta pública deve conter somente os dados comerciais necessários. Testar link expirado, revogado e proposta alterada.

## 7. Configuração inicial — parcial

- Feito. A página inicial tem aviso sobre a meta padrão de 30%, e o cálculo exibe a meta usada.
- Falta. Criar fluxo de primeiro acesso com cadastro da primeira impressora, primeiro filamento, tarifa de energia e meta de margem. Levar ao primeiro cálculo e indicar onde alterar a meta depois.

## 8. Testes automáticos dos fluxos críticos — parcial

- Feito. Há validações pontuais da API de Análise, das janelas de Preço e do cache. A compilação Java do código principal passou no Criare3D.
- Falta. Automatizar isolamento de lojas, recursos ligados e desligados, venda parcial, cancelamento e reservas. Colocar testes Java e `typecheck` do app na validação de cada mudança. Ao rodar a suíte Java, revisar o bloqueio conhecido de assinaturas em `ConsolidacaoIntegrationTest.java`. No app, revisar o erro conhecido de tipo do ref em `shell-text-input.tsx`.

## 9. Limpeza de UX e textos — parcial

- Feito. Ajustados textos do seletor de cálculos do orçamento e o contraste de **Pronto**, **Vendido** e da etiqueta de saída do estoque. Cadastro de peça mostra miniatura e galeria fora de **Ver dados** quando o .3mf contém imagens.
- Falta. Revisar atalhos duplicados, ajuda e demonstrações. Alinhar os textos ao comportamento entregue, inclusive diferenciar registro manual de vendas de integração com plataformas. Validar os ajustes de interface no Expo Go, em tema claro e escuro.