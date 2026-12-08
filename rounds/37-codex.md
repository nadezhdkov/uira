**BLOCKING**

- Nenhum identificado. O bloqueio de `Array[?T]` está resolvido em `1aa1e80`: confirmei compilação e emissão em memória de `Array[?String]`, `set(null)` e `Array[?Array[String]]`.

**NON-BLOCKING**

- O ADR ainda mantém “`f((String[]) null)` cannot be written”, contradizendo a nova ressalva sobre parâmetros nullable. Remover ou qualificar essa frase.
- A perda de informação genérica dentro de arrays continua, agora documentada como limitação.

Validação: **129/129** checks do verificador passaram; o programa `java_arrays` atualizado compilou e emitiu bytecode sem diagnósticos. Não executei a suíte completa. Nenhum arquivo escrito.