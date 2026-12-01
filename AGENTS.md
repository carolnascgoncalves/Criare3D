## Análise da loja

- [x] Analise-preco.sql: removido `registros>=3 OR ganho<0`, agora qualquer venda com `ganho<0` (margem abaixo da meta) aparece, mesmo 1 registro.
- [x] store-analysis.tsx: texto explicativo ao escolher filtro (Todos/Preço/Impressão/Estoque).
- [x] home.tsx: aviso normal na página inicial sobre margem padrão 30% com "Entendi" para fechar.
- [x] Contexto atual nos dois AGENTS.md: atualizado com a etapa 7 pendente e detalhes das mudanças.

Passo a passo de teste e commit:
1. Verificar que ao escolher filtro "Preço" na análise da loja, o texto explica que a margem está abaixo da meta definida.
2. Verificar que ao abrir a home sem definir margem, aparece o aviso normal dizendo que está usando 30% como padrão e como "Entendi".
3. Confirmar que a análise da loja mostra sugestões com 1 registro vendidos, com margem abaixo da meta.

Commit: Ajustes finais na análise da loja: SQL, aviso de margem padrão e textos explicativos nos filtros.