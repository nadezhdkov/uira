**Ainda há 2 BLOCKING.**

- **BLOCKING — classes internas perdem a checagem de `T`.** Para Java `Outer.Inner<T>` não estática, com `Inner(T v)`, `Outer.Inner[String](o, 42)` compila **sem diagnóstico**. O parâmetro sintético do outer faz `JavaIndex.describe` abandonar a assinatura genérica; o argumento vira `Object`, mas o resultado continua `Inner[String]`. Ler `get()` produz cast de `Integer` para `String`. Entrada nova: [Checker.java:928](/home/hope/Documents/projects/uira-generic-reads/prototype/src/uirac/Checker.java:928).

- **BLOCKING — bounds genéricos não são validados.** Para `Bound<T extends Number>` com construtor `Bound(T)`, `Outer.Bound[String]("wrong")` passa pela seleção e gera **U0999: invalid IR**, pois o descritor exige `Number`. A construção verifica apenas a quantidade dos argumentos de tipo: [Checker.java:891](/home/hope/Documents/projects/uira-generic-reads/prototype/src/uirac/Checker.java:891). Deve rejeitar com diagnóstico normal antes de produzir IR.

Reproduzi ambos com fixtures Java compiladas em memória, sem editar arquivos. Não executei a suíte completa.