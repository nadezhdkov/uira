Dois programas seguros continuam rejeitados:

1. **O teste do `while` não refina o corpo** — `Checker.java:173`; a mesma limitação existe em `IrVerifier.java:103`.

```uira
package probe

fn f(s: ?String) {
    var t = s
    while t != null {
        println(t.length())
        t = null
    }
}
```

Produz **U0304** em `t.length()`. O corpo só executa quando `t` não é nulo; atribuir `null` depois da chamada encerra o loop na próxima avaliação. Esquecer o refinamento anterior ao loop é correto, mas falta aplicar a prova fornecida pela condição.

2. **Atribuição garantida antes do único `break` é ignorada.**

```uira
package probe

fn f() -> Int {
    var x: Int
    while true {
        x = 1
        break
    }
    return x
}
```

Produz **U0215** em `return x`, embora toda saída do loop tenha atribuído `1`. Checker e IrVerifier descartam o estado de atribuição das saídas por `break`.

São limitações conservadoras; a segunda está explicitamente documentada no changelog. Nenhuma demonstra execução incorreta ou quebra de segurança de tipos.

NON-BLOCKING