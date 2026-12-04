# COST3D — plano de trabalho

O app Expo fica na raiz de `cost3d-app`. A API Java e o site legado ficam em `cost3d-app/Criare3D`. Use esse Criare3D para alterações e testes do backend. Mantenha o status das etapas sincronizado nos dois AGENTS.md. Rode os testes de cada etapa junto com a mudança. Marque como pendente o que ainda depender de validação.

## A cada entrega

- Siga a ordem definida das etapas (1 → 2 → 3 → 4 → 5 → 6, e assim por diante). Só inicie a próxima quando todos os itens da etapa atual estiverem concluídos e validados.
- Atualize os dois AGENTS.md a cada mudança que afete o plano. Registre na etapa certa o que foi feito, o que falta e o que já foi validado.
- Na resposta de toda alteração, inclua um passo a passo de como testar. Informe a tela ou o comando, os dados de exemplo quando necessários e o resultado esperado. Diga quais testes já foram executados e o que ainda precisa de validação.

## 1. Permissões por loja — parcial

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

- Pendente. Completar o mapa de rotas diretas e indiretas. Verificar todos os endpoints do site legado para garantir que a checagem `adminConsole.temRecurso()` está presente em todos os controllers que expõem módulos controlados por recursos. Faltam validar rotas adicionais.

- Falta. Validar recurso ligado, recurso desligado com 403, isolamento entre empresas e conta comum sem acesso ao painel administrativo. Conta comum de loja com recurso ligado deve usar o módulo normalmente.

- Próximo passo: Executar testes em cada endpoint com recurso ligado/desligado para confirmar comportamento esperado.

## 2. Ciclo de orçamento e venda — parcial

- Feito. Corrigida a abertura de rascunho com a ação **Continuar rascunho**. Aprovar e voltar para rascunho invalidam o cache de orçamento e estoque. Registrar ou cancelar venda de lote também invalida consultas relacionadas. Em **Outras vendas**, lista e resumo são recarregados juntos. Teste simulado confirmou saldo 4 → 2 → 4 e descarte de resposta com revisão antiga.
- Falta. Validar ponta a ponta com API e app. Rascunho → enviado → aprovado → seis unidades produzidas → duas vendidas → quatro disponíveis → cancelamento de uma. Conferir saldo, reservas, consumo de filamento, lucro e extrato. Simular repetição do envio após falha de rede e verificar que a venda não duplica.

## 3. Análise da loja — parcial

- Feito. O cálculo mostra margem estimada, meta e aviso abaixo da meta antes de salvar. **Preço** inclui vendas de hoje e o simulador usa a mesma janela. Os indicadores comparativos continuam usando dias completos. Vendas abaixo da meta podem aparecer mesmo quando a média do período está acima. O filtro escolhido é preservado ao trocar de período, e tocar em 7, 30 ou 90 dias faz nova consulta. Dois testes isolados da API passaram para as janelas e o simulador. A regra de margem nos três períodos passou com dados simulados.
- Falta. Revisar no detalhe margem apurada, meta, unidades e origem dos valores (reais, estimados ou mistos).
- Reposição. O filtro já existe no app. Falta integrar no Criare3D deste workspace o cruzamento por ID da peça, com janela fixa de 14 dias completos e saldo disponível descontando reservas. Validar 9 vendidas com saldo 2 ou zero (alerta), saldo suficiente ou ausência de vendas recentes (sem alerta).

## 4. Navegação entre app e site — parcial

- Feito. **Mais → Outras vendas** abre a tela do app. Rotas bloqueadas tratadas na etapa 1 exibem aviso no lugar do redirecionamento automático.
- Falta. Fazer o menu desktop também abrir **Outras vendas** no app. Sinalizar antes do clique quando o frete do orçamento abrir no site. Ao migrar o fluxo completo, usar a tela do app. Revisar atalhos de módulos desativados em todos os menus e identificar demonstrações antes do clique.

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
