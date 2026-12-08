Encontrei **dois problemas bloqueantes**. A invariância na atribuição está correta; a principal brecha está nas chamadas Java que descartam argumentos de tipos parametrizados.

Revisão estática, sem escrever arquivos. Executei a validação estrutural do corpus e consultei as interfaces do JDK 21 com `javap`; **não executei `make m1`**, pois ele apaga e gera arquivos.

**BLOCKING**

1. **`Map.putAll` permite misturar mapas incompatíveis, mesmo usando apenas tipos Uira.**  
   [JavaIndex.java](/home/hope/Documents/projects/uira-generics/prototype/src/uirac/JavaIndex.java:181) reconhece somente parâmetros que são diretamente `TypeVarSig`. O parâmetro `Map<? extends K, ? extends V>` vira simplesmente `Map`, sem restrições. [Checker.member](/home/hope/Documents/projects/uira-generics/prototype/src/uirac/Checker.java:1465) então aceita:

   ```text
   let strings = MutMap[String, String]()
   let numbers = MutMap[String, Long]()
   strings.put("k", "text")
   numbers.putAll(strings)
   ```

   `putAll` retorna `Unit`, portanto nem a limitação de resultados `?Long` impede essa chamada. Um mapa declarado com valores `Long` passa a conter `String`. Invertendo a direção, uma leitura de um mapa de strings contaminado termina em `ClassCastException`.

   Isso é diferente de deliberadamente entregar uma coleção a uma API Java raw: aqui os dois argumentos possuem tipos conhecidos, e o compilador silenciosamente perde a restrição Java. É necessário validar esses parâmetros ou rejeitar explicitamente as assinaturas ainda não suportadas.

2. **Argumentos genéricos em tipos primitivos são silenciosamente ignorados.**  
   O parser agora aceita `Name[T]`, mas [Checker.type](/home/hope/Documents/projects/uira-generics/prototype/src/uirac/Checker.java:446) verifica argumentos indevidos somente no ramo `default`. Assim, `Int[String]`, `Bool[MissingType]`, `Long[String]` e `Unit[String]` seguem pelos ramos primitivos sem validar seus argumentos. Isso também funciona dentro de `MutList[Int[MissingType]]`.

   O compilador aceita sintaxe não suportada e pode esconder nomes inexistentes. Contradiz a afirmação de que somente os três tipos `Mut*` aceitam argumentos.

**NON-BLOCKING**

- **Invariância e conversão para view estão corretas.** [assign](/home/hope/Documents/projects/uira-generics/prototype/src/uirac/Checker.java:680) exige igualdade dos argumentos: `MutList[Sub]` não vira `MutList[Super]`. Permite `MutList[T] → [T]`, rejeita o inverso e rejeita resultados Java raw atribuídos a `MutList[T]`, inclusive após remover sua nulabilidade. O verificador de IR acompanha essa regra.

- **Heap pollution por Java raw permanece possível.** Uma API que recebe `List` pode inserir um `Integer` numa `MutList[String]`. ADR 0006 permite fornecer coleções mutáveis a Java; ADR 0001 não estabelece claramente que toda incompatibilidade de classe deva virar `BoundaryViolation`. O `checkcast` gerado impede consumir aquele `Integer` como `String`, mas lança `ClassCastException`. Portanto, não chamaria isso isoladamente de violação comprovada da garantia de nulabilidade; também não descreveria a implementação como proteção completa contra heap pollution. A política e a exceção esperada precisam ficar explícitas e ter teste de interop.

- **Null produzido por Java durante iteração é verificado.** [ForIn](/home/hope/Documents/projects/uira-generics/prototype/src/uirac/Checker.java:583) usa `Iterator.next` com `checked=true`; o emissor chama `Boundary.nonNull` antes do cast/unboxing. Isso vale também para uma `MutList` recebida como `[T]`. Não encontrei o suposto vazamento de null para uma variável não nula.

- **`Map.get` com valor record está correto.** O resultado recebe cast para `?Record`; acesso direto a componente exige narrowing, `expect` ou `??`. O caso `collections` cobre esse caminho. Um stub `nonnull` adiciona a checagem de null antes do cast.

- **Boxing funciona para parâmetros diretamente substituídos.** `MutList[Int].add(5)` mantém o descriptor `(Object)boolean` e insere boxing; `Int → Long` acontece antes do boxing. Entretanto, `contains(5)` e `MutMap[Int, String].get(5)` são rejeitados: seus parâmetros Java são `Object`, não variáveis de tipo. É uma limitação de resolução/boxing, não bytecode inválido. A frase “argumentos Int/Bool/Long são boxed” precisa dessa ressalva.

- **A restrição de owner é conservadora, mas a documentação exagera sua uniformidade.** JDK 21 `List` e `Set` redeclaram `add(E)`; portanto, essas chamadas não caem indevidamente em `Collection.add`. Os construtores expõem a interface, não `ArrayList[T]`; esse último tipo genérico nem é suportado. Para métodos realmente herdados, a filtragem pode produzir U0203 antes de alcançar o U0901 anunciado, especialmente com argumentos primitivos.

- **A especulação do parser restaura corretamente o cursor, mas pode piorar diagnósticos.** `lastLine()` deriva do cursor restaurado; não há posição global de parsing para restaurar. `xs [1]`, um nome minúsculo seguido de `[` e um nome maiúsculo seguido apenas de uma lista não são consumidos como construção genérica sem o `(...)` completo. Indexação continua não implementada. Porém, o `catch` também engloba erros dentro dos argumentos do construtor: uma construção malformada pode perder seu diagnóstico original e ser reinterpretada como nome seguido de lista. Convém confirmar a construção após `](` e preservar os erros seguintes.

- **Stubs: merge correto, cobertura e versionamento limitados.** As declarações correspondem a métodos existentes; contratos iguais aos stubs do projeto coexistem, e divergências produzem U0401, sem override silencioso. O intervalo `[21,22)` é ignorado pelo leitor atual. `CompilerTest` desativa os stubs shipped para toda a suíte, portanto seus resultados não demonstram compatibilidade com o comportamento padrão; `RunTest` usa o padrão. Também permanece texto obsoleto na introdução da matriz dizendo que nada do corpus roda.

**Sobre “M1 gate passes: 14/14 positivo, 18/18 negativo”**

Confirmei **14 e 18 casos**, listas completas sem duplicatas e corpus estruturalmente válido. O gate não é apenas uma contagem: `make m1` depende da compilação/execução e comparação das expectativas pelo `RunTest`.

Contudo, **não confirmei uma execução bem-sucedida nesta revisão**. A afirmação é precisa se apoiada por uma execução limpa desse commit. Mesmo assim, significa apenas que o corpus definido passou — não que a implementação seja genericamente sound, que todos os métodos Java sejam suportados ou que o milestone esteja aprovado. Os bloqueantes acima podem coexistir com um gate verde.