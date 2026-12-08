Dois bloqueios na resolução; não identifiquei um novo caso de descriptor inválido ou falha de verificação da JVM.

- **BLOCKING — varargs com aridades diferentes podem derrubar o compilador.** [Checker.java:1859](/home/hope/Documents/projects/uira-overloads/prototype/src/uirac/Checker.java:1859) compara listas cujo tamanho é a aridade declarada, não a aridade expandida. Com `f(String, String...)`, `f(Object...)` e chamada `f("a", "b")`, comparar `[String, String]` com `[Object]` acessa `o.get(1)` e lança `IndexOutOfBoundsException`. É necessário comparar os parâmetros expandidos, incluindo a regra para cauda vazia.

- **BLOCKING — substituição genérica apaga a distinção entre primitivo e referência.** [Checker.java:1724](/home/hope/Documents/projects/uira-overloads/prototype/src/uirac/Checker.java:1724) usa `paramType` também para determinar a fase. Uma factory Java retornando `Box<Long>`, com overloads `set(T)` e `set(long)`, faz ambos parecerem `(Long)` para `box.set(1L)`. [mostSpecific:1862](/home/hope/Documents/projects/uira-overloads/prototype/src/uirac/Checker.java:1862) escolhe o primeiro, podendo chamar `(Object)` com boxing em vez de `(J)`. Os descriptors continuam válidos, mas o comportamento depende da ordem dos métodos no classfile. A fase precisa preservar a representação Java do parâmetro substituído.

- **NON-BLOCKING — documentação desatualizada.** `prototype/README.md` ainda descreve resolução por igualdade exata; ADR 0017 afirma que nenhum teste mudou de escolha, mas `which(Both())` mudou deliberadamente.

- **Testes faltantes:** os dois casos acima; varargs com zero elementos, widening e boxing; ambiguidade `(Int, Long)` × `(Long, Int)`; `null` com referência mais específica; `[T]` diante de `Collection`/`Iterable`/`Object`; regressões de `contains(5)`, `append`, `abs(1)`/`abs(1L)` e `MutMap.put`; atribuição e `==` entre subtipos Java passando pelo verifier.

Por inspeção, os caminhos comuns de boxing/widening preservam `m.desc()` e inserem as conversões necessárias. O verifier aceitar mais relações que o checker — como listas para `Collection` — não contorna as restrições, pois só roda sem diagnósticos do checker.

Revisão estática; não executei testes nem escrevi arquivos.