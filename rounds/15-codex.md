Cinco mudanças antes do merge, em ordem:

1. **BLOCKING — diagnosticar nomes de arquivo inválidos antes da emissão.** `x.y.uira`, contendo `package p fn f() {}`, compila sem diagnóstico, produz `X.yFile` e lança `IllegalArgumentException: Invalid class name: p/X.yFile` em `Emitter.emit`. Reproduzido com Java 25, compilação em memória. `Main.run` deixa a exceção escapar.

2. **BLOCKING — separar símbolos privados por arquivo dos símbolos do pacote.** Reproduzido:
   ```text
   a.uira: package p private fn f() -> Int { return 1 }
   b.uira: package p pub fn f() -> Int { return 2 }
   c.uira: package p fn g() -> Int { return f() }
   ```
   Ordem `a,b,c`: U0502 em `g`; ordem `b,a,c`: sucesso, chamando `BFile.f`. `Module.declare` conserva apenas o primeiro símbolo. Pior: `a=private f`, `b=pub f`, `c=pub f` passa **sem U0207**, também reproduzido. O primeiro privado mascara duplicações públicas posteriores.

3. **BLOCKING — detectar colisão entre classe gerada e classe Java usada.** Contraprograma por inspeção:
   ```java
   // Classpath: p.FooFile
   public class FooFile {
       public static int answer() { return 7; }
   }
   ```
   ```text
   // foo.uira
   package p
   import p.FooFile
   pub fn g() -> Int { return FooFile.answer() }
   ```
   O checker valida `answer` na classe Java; o emitter gera outra `p.FooFile`, sem `answer`. Com a saída precedendo a biblioteca, `g()` termina em `NoSuchMethodError`. Não executei este caso.

4. **BLOCKING — extrair corretamente o basename no Windows.** Reproduzido via `Compiler.Source("sub\\foo.uira", ...)`: classe gerada `Sub\fooFile`, em vez de `FooFile`. `fileClassName` reconhece apenas `/`, mas `Main` fornece `Path.toString()`. O mesmo projeto muda de ABI conforme o sistema operacional.

5. **NON-BLOCKING — fortalecer os testes com esses programas e permutações.** A verificação de determinismo recompila a mesma pasta na mesma ordem; passa apesar do defeito 2. Não comprova independência da ordem dos fontes. Os testes positivos não são totalmente vacuosos: `MultiCaller` executa chamadas reais. Acrescentar as permutações e verificar o owner escolhido no IR.

Não encontrei NPE de `FnSym.sig`: tipo desconhecido, arquivo importado com parse inválido e declaração duplicada produziram diagnósticos nos probes. Todas as funções retidas recebem assinatura, inclusive duplicadas.

Import seguido de declaração local e privado em A com import em B seguem a precedência documentada. Função versus classe Java favorece explicitamente a função; sem regra de ambiguidade definida, não classifico isso como bug.

**BLOCKING**