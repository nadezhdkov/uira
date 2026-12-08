1. **String raw dentro de interpolação é rejeitada.**
   ```uira
   package p
   fn f() -> String { return "{r"\"}" }
   ```
   Esperado: uma barra invertida. Obtido: U0102, “unterminated string”. `Parser.java:81–83` trata a barra como escape mesmo dentro de `r"..."`; `pieces()` repete o erro.

2. **Chamada após text block válido não funciona.**
   ```uira
   package p
   fn f() -> String { return """
     a
     """.trim() }
   ```
   Obtido: U0101, “expected an expression, found `.`”. `lastLine()` usa a linha da abertura da string; o ponto está na linha do fechamento. A chamada deveria retornar `"a"`.

3. **CRLF vaza para o valor do text block.** Salve este programa com CRLF:
   ```uira
   package p
   fn f() -> String { return """
     a
     """ }
   ```
   O literal produzido é `"a\r"`, não `"a"`. `dedent()` remove somente `\n` da quebra anterior ao fechamento, deixando metade da quebra no conteúdo.

4. **Diagnóstico de interpolação aponta para outro lugar.**
   ```uira
   package p
   fn f() -> String { return """
     {missing}
     """ }
   ```
   `missing` está em **3:4**; o parser atribui **2:29**. `pieces()` calcula posições sobre o conteúdo já desindentado, usando a posição das aspas de abertura. O diagnóstico posterior herda essa posição falsa.

Reproduzidos com o parser compilado existente; nenhum desses casos lançou exceção diferente de `ParseError`.

**BLOCKING**