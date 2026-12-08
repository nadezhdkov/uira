- **Resolvido:** o crash ao comparar varargs de aridades diferentes; as listas agora têm o mesmo tamanho.
- **Resolvido:** `Box<Long>.set(1L)` seleciona `set(long)` antes de `set(T)`, independentemente da ordem.
- **Ainda BLOCKING:** varargs sem argumentos perdem a informação do tipo da cauda. Com `f(Object...)` e `f(String...)`, `f()` produz duas listas vazias e `mostSpecific` escolhe o primeiro, podendo selecionar `Object...`. Com `f(String...)` e `f(StringBuilder...)`, aceita arbitrariamente em vez de U0204. A [construção das listas](/home/hope/Documents/projects/uira-overloads/prototype/src/uirac/Checker.java:1740) precisa preservar essa comparação. O teste `va()` não cobre isso: apenas `va(Object...)` é aplicável.

Revisão estática, sem executar testes ou escrever arquivos.