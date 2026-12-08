**Não encontrei BLOCKING restante.**

- Nenhum caminho aceita injeção via `assign` sem o `widen` correspondente.
- `if`/`match` com ramos mistos `T`/`Result` são rejeitados com **U0202**.
- Validação em memória com `-Xverify:all`: `??`, retorno/`let` com `if`, `match`, listas e `this.x = 2` passaram. `ResultCaller`: **10/10**.
- Literais de mapa e argumentos padrão são rejeitados pelo parser.

Nenhum arquivo alterado.