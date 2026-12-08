**Ainda há BLOCKING.**

- **BLOCKING — `?` propaga `Err` sem validar `E`.** [Emitter.java:560](/home/hope/Documents/projects/uira-result/prototype/src/uirac/Emitter.java:560). Reproduzi via Java: passei `Err(IllegalStateException)` para parâmetro `Result[Int, IOException]`; a função devolveu o mesmo objeto como `Result[String, IOException]`. Falta validar o payload contra `E` antes da propagação. Reutilizar o objeto é correto quando o erro satisfaz o contrato.

- **BLOCKING — `curRet` vaza para construtores.** [Checker.java:1628](/home/hope/Documents/projects/uira-result/prototype/src/uirac/Checker.java:1628). `fn r() -> !Int { return 1 }` seguido de `class C { init() { let x = r()? } }` produz **U0999**, pois `checkInit` não reinicializa `curRet`. O verificador impede a emissão, mas o checker deveria rejeitar com diagnóstico normal.

- **BLOCKING — injeção aceita sem conversão nos campos.** [Checker.java:851](/home/hope/Documents/projects/uira-result/prototype/src/uirac/Checker.java:851). `class C { let x !Int = 1 }` produz **U0999**: `assign` aceita, mas inicializadores e `assignField` não aplicam `widen` para construir `Result.ok`.

Validação em memória, sem alterações: `-Xverify:all` passou para `1 + r?` e `try` contendo essa expressão; todos os prefixos dos dois novos programas de execução passaram sem crash. Isso não cobre todas as posições enumeradas.