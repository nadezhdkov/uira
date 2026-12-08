**Ainda há 2 BLOCKING.**

- **BLOCKING — bounds parametrizados são apagados.** [JavaIndex.java:295](/home/hope/Documents/projects/uira-construct-fix/prototype/src/uirac/JavaIndex.java:295) reduz `Comparable<String>` a `Comparable`. Reproduzi `Bound<Int>(42)` — na sintaxe Uira, `Bound[Int](42)` — aceito sem diagnóstico para `Bound<T extends Comparable<String>>`. Um construtor que executa `v.compareTo("x")` provoca `ClassCastException`. Conferir todas as interseções não resolve a perda dos argumentos genéricos.

- **BLOCKING — ausência de `InnerClasses` reabre a falha anterior.** [JavaIndex.java:277](/home/hope/Documents/projects/uira-construct-fix/prototype/src/uirac/JavaIndex.java:277) retorna falso sem a entrada. Removendo somente esse atributo de uma fixture compilada, `Outer.Inner[String](o, 42)` volta a compilar sem diagnóstico: o construtor perde a assinatura genérica, mas `get()` promete `String`. É necessário rejeitar também a assinatura incompatível com os parâmetros sintéticos.

- **MINOR — arrays válidos são rejeitados.** [Checker.java:916](/home/hope/Documents/projects/uira-construct-fix/prototype/src/uirac/Checker.java:916) trata arrays como `Object`, rejeitando bounds `Serializable` e `Cloneable`. Reproduzi o primeiro.

Não identifiquei outro escape nos demais casos: `Unit` e `?T` são rejeitados antes; `Object` funciona como bound universal. Classes membro de interfaces são implicitamente estáticas; membros não estáticos de enums e outers genéricos são barrados com o atributo presente. Locais/anônimas comuns do javac esbarram na visibilidade.

Provas de compilação em memória; sem alterações ou execução da suíte completa.