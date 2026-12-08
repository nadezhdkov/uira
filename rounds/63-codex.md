**Sim, permanecem 2 BLOCKING confirmados.**

- **BLOCKING — getter deixa escapar `null`.** [Emitter.java:144](/home/hope/Documents/projects/uira-construction-safety/prototype/src/uirac/Emitter.java:144) emite `getfield; areturn` sem checagem. Reproduzi `Base : Widget` com `pub let title String = "ok"` e `Bad : Base` com `override fn hook() { println(title) }`: compila sem diagnóstico e imprime **`null`** durante o construtor Java. Afeta campos herdados, acesso externo e chamadas Java ao getter.

- **BLOCKING — método herdado usa `this` antes de `super`.** [Checker.java:1363](/home/hope/Documents/projects/uira-construction-safety/prototype/src/uirac/Checker.java:1363) retorna pelo fallback Java antes de executar `thisUnsafe`. Reproduzi `Bad : Widget { init() { super(tag() ?? "fallback") } }`: checker e verificador de IR aceitam; a JVM rejeita com **`VerifyError: uninitializedThis`**.

- **MINOR — lambda em `super(...)` rejeitada indevidamente.** [Checker.java:1560](/home/hope/Documents/projects/uira-construction-safety/prototype/src/uirac/Checker.java:1560) chama `expr` antes da resolução contextual. `Thread` com `super({ -> println("ok") })` produz U0202, embora o parâmetro seja `Runnable`.

- **MINOR — documentação superestima a garantia.** [ADR 0020:24](/home/hope/Documents/projects/uira-construction-safety/docs/decisions/0020-extending-java-classes.md:24), changelog e roadmap anunciam segurança das leituras/construção que os dois contraexemplos invalidam.

Validação pontual em memória usando o build existente; revisão sem alterações.