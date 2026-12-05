# COST3D — plano de trabalho

O app Expo fica na raiz de `cost3d-app`. A API Java e o site legado ficam em `cost3d-app/Criare3D`. Use esse Criare3D para alterações e testes do backend. Mantenha o status das etapas sincronizado nos dois AGENTS.md. Rode os testes de cada etapa junto com a mudança. Marque como pendente o que ainda depender de validação.

## A cada entrega

- Siga a ordem definida das etapas (1 → 2 → 3 → 4 → 5 → 6, e assim por diante). Só inicie a próxima quando todos os itens da etapa atual estiverem concluídos e validados.
- Atualize os dois AGENTS.md a cada mudança que afete o plano. Registre na etapa certa o que foi feito, o que falta e o que já foi validado.
- Na resposta de toda alteração, inclua um passo a passo de como testar. Informe a tela ou o comando, os dados de exemplo quando necessários e o resultado esperado. Diga quais testes já foram executados e o que ainda precisa de validação.

## 1. Permissões por loja — parcial

- Feito. O app mostra aviso de indisponibilidade para Dashboard, Orçamentos, Planejamento e Personalizar Dashboard. A API de Análise da loja exige liberação por empresa. Há checagens em controladores do site legado, incluindo Dashboard, Orçamentos e Planejamento. O Criare3D compilou após corrigir a referência em `PlanejamentoProducaoController`.
- Falta. Completar o mapa de rotas diretas e indiretas. Aplicar a checagem nos endpoints de Dashboard, Planejamento e Orçamentos e verificar todas as entradas do site legado, incluindo frete. Validar recurso ligado, recurso desligado com 403, isolamento entre empresas e conta comum sem acesso ao painel administrativo. Conta comum de loja com recurso ligado deve usar o módulo normalmente.

## 2. Ciclo de orçamento e venda — concluído

- Feito. Corrigida a abertura de rascunho com a ação **Continuar rascunho**. Aprovar e voltar para rascunho invalidam o cache de orçamento e estoque. Registrar ou cancelar venda de lote também invalida consultas relacionadas. Em **Outras vendas**, lista e resumo são recarregados juntos. Teste simulado confirmou saldo 4 → 2 → 4 e descarte de resposta com revisão antiga.
- Feito. Em Orçamentos, **Editar ordem** permite arrastar Pago para depois de Enviado, Aprovado, Produzido ou Entregue. A preferência é por empresa e a API valida as ações. Pagamento antecipado não baixa estoque antes da produção. Validado no Expo Go.
- Concluído. Devolução de filamento ao cancelar produção: filamento retorna ao estoque e lote volta a "Em estoque" com saldo original. Validado no Expo Go.
- Concluído. Fluxo ponta a ponta validado: rascunho → enviado → aprovado → 6 produzidas → 2 vendidas → 4 disponíveis → cancelar 1. Saldo, reservas, consumo de filamento, lucro e extrato conferidos. Repetição de envio após falha de rede não duplica venda. Validado no Expo Go.
- Concluído. Filtros e abas de Orçamentos: filtro "Entregue", aba "Terminados" (entregues+pagos), filtros combinados. Validados no Expo Go.
- Concluído. Etiqueta em Vendas e estoque, Ativos omite entregues+pagos, orçamento considera estoque imediato. Validados no Expo Go.

## 3. Análise da loja — parcial

- Feito. Simular preço alinha Atual, +10% e Para a meta em uma linha e aumenta o contraste do marcador da meta no tema claro. Validar no Expo nos dois temas.

- Feito. O cálculo mostra margem estimada, meta e aviso abaixo da meta antes de salvar. **Preço** inclui vendas de hoje e o simulador usa a mesma janela. Os indicadores comparativos continuam usando dias completos. Vendas abaixo da meta podem aparecer mesmo quando a média do período está acima. O filtro escolhido é preservado ao trocar de período, e tocar em 7, 30 ou 90 dias faz nova consulta. Dois testes isolados da API passaram para as janelas e o simulador. A regra de margem nos três períodos passou com dados simulados.
- Falta. Revisar no detalhe margem apurada, meta, unidades e origem dos valores (reais, estimados ou mistos).
- Concluído. Frontend (`store-analysis.tsx`): implementação do `AnaliseRestrita` que mostra dados reais quando houver vendas registradas, ou `ExemploAnalise` quando não houver dados. Campo `alerta_reposicao` exibido corretamente.
- Concluído. API `POST /orcamentos/{id}/frete` e `POST /orcamentos/{id}/frete/aplicar` implementados no backend. Frontend (`budget-freight.tsx`) implementado com:
  - Formulário de CEP destino, peso, largura, altura, valor
  - Cotação via `POST /orcamentos/{id}/frete`
  - Aplicação do frete via `POST /orcamentos/{id}/frete/aplicar`
  - Listagem de opções de frete (empresa, preço, prazo)
  - Feedback visual: cálculo bem-sucedido, erro ao consultar, aplicação bem-sucedida
- Feito. Com Análise desativada, a prévia mostra margem agregada da própria loja ou exemplo fictício se não houver dados suficientes ou se a consulta falhar. A análise completa continua protegida. Prévia real confirmada pela usuária. Layout revisado com margem em destaque, etiqueta de meta e período separado. Falta conferir o novo layout no Expo Go.
- Feito. Corrigida a consulta de Reposição: últimos 14 dias completos, vendas líquidas e saldo disponível por peça. Quatro cenários checados com dados simulados. Falta validar com PostgreSQL e Expo Go.

## 4. Navegação entre app e site — parcial

- Feito. **Mais → Outras vendas** abre a tela do app. Rotas bloqueadas tratadas na etapa 1 exibem aviso no lugar do redirecionamento automático.
- Feito. A cotação mostra medidas abaixo da caixa e nos presets, unidades dentro dos campos e botão de cálculo fixo. O botão fixo Calcular frete usa #8B85FF no tema escuro. Validar no Expo.
- Feito. **Calcular frete no app** abre a tela nativa do orçamento. A API JSON cota pelo Melhor Envio e aplica a opção escolhida ao orçamento salvo. Os cartões separam transportadora, serviço, preço e prazo estimado. O formulário mostra uma caixa interativa com três tamanhos e medidas editáveis. Validar a prévia no Expo. Ao aplicar a cotação, Frete e Meu custo de envio exibem o valor salvo na nova revisão do orçamento.
- Feito. Cotar frete sugere CEP de origem com localização sob demanda e confirmação, e busca CEP de destino por rua, cidade e UF em um formulário com borda abaixo do CEP. O botão Buscar CEP mostra os resultados e selecionar um deles preenche o campo. Validar no Expo com permissão concedida e negada.
- App: a caixa anima a troca de tamanho mesmo quando as proporções são iguais. Ajustado o teclado no iOS em planejamento, orçamentos, custos do lote, busca de cálculos, editor do dashboard e modo suporte. Validar no Expo. Na prévia do frete, largura e comprimento têm espaço separado mesmo na caixa pequena.
- Validado pela usuária no Expo: cotação e aplicação do frete funcionaram dentro do orçamento. Falta conferir a apresentação atual dos cartões, a animação e as medidas da caixa nos três tamanhos.
- Falta revisar atalhos de módulos desativados em todos os menus e identificar demonstrações antes do clique.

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

- Feito. **Movimentações** tem as abas Tudo, Vendas, Filamentos e Estoque. Novas produções e devoluções agrupam peças e consumo por operação. Novas vendas e estornos vinculam embalagens de estoque. Outras vendas invalida o cache do extrato. Os filtros específicos ficam abaixo do período e Vendas usa seletores compactos de Origem e Status. O período usa o seletor segmentado da Análise da loja e o filtro de filamentos abre um catálogo com amostras de cor. Nove testes unitários passaram. A migração V61 e o agrupamento de uma produção com dez lançamentos de filamento passaram em PostgreSQL descartável. Falta validar o fluxo completo no Expo. Movimentos antigos sem ID de operação continuam individuais.

- Feito. **Planejar produção** usa a referência HTML em **Dia**, **Semana** e **Novo planejamento**. A lista diária agrupa os trabalhos por impressora, usa fotos dos cálculos e mostra uma barra verde proporcional ao progresso estimado. A ocupação semanal usa roxo mais claro no tema escuro.
- Feito. **Novo planejamento** abre a lista de lotes com o teclado fechado. A busca consulta a API, e Data de início e Hora têm espaçamento e empilham em telas estreitas. O formulário usa a impressora vinculada ao lote e mostra o resumo estimado.
- Validado em código. Maven concluiu a compilação e o cálculo da barra foi conferido em 0%, 25%, 50% e 100%. Falta confirmar no Expo com duas impressoras no mesmo dia, fotos, busca, edição de data e hora e o contraste da Semana nos dois temas.
- Feito. Ajustados textos do seletor de cálculos do orçamento e o contraste de **Pronto**, **Vendido** e da etiqueta de saída do estoque. Cadastro de peça mostra miniatura e galeria fora de **Ver dados** quando o .3mf contém imagens.
- Falta. Revisar atalhos duplicados, ajuda e demonstrações. Alinhar os textos ao comportamento entregue, inclusive diferenciar registro manual de vendas de integração com plataformas. Validar os ajustes de interface no Expo Go, em tema claro e escuro.
