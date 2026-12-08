**Ainda há BLOCKING.**

- **`??` aceita injeção sem converter o valor** em [Checker.java:1543](/home/hope/Documents/projects/uira-result/prototype/src/uirac/Checker.java:1543). Reproduzi:
  ```uira
  fn f() -> !Int {
      let m = MutMap[String, !Int]()
      return m.get("x") ?? 1
  }
  ```
  Produz **U0999**: ramo `else` é `Int`, mas o `if` é `!Int`. `assign` aceita a injeção; `coalesce` precisa aplicar `widen` ao fallback ou rejeitá-lo com diagnóstico normal.

A correção de `!!Int` foi confirmada: **U0202**. `ResultCaller`: **10/10** com `-Xverify:all`. Nenhum arquivo alterado.