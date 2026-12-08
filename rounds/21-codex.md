Não encontrei problemas concretos nos casos examinados.

Os probes passaram para `match` como operando, bindings em loops com `continue`, matches aninhados, braços retornando variantes diferentes, enum chamado `println` ou `String` e `match` final em função `Unit`. Binding nullable usado como não-null foi corretamente rejeitado com U0304.

Validação por compilação e execução em memória com JDK 25; não executei a suíte completa.

NON-BLOCKING