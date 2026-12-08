**Sim, ainda há BLOCKING.** Confirmei em memória dois casos aceitos sem diagnóstico:

- `<U extends Number> U f(C<U> other) { return other.v; }`: `c.f(c)` com `c: C[String]` passa. `C<U>` vira cru, perde o bound e a leitura Java causa `ClassCastException`.
- `<U, V extends U> void put(C<U> dst, V value) { dst.v = value; }`: `c.put(c, 42)` passa e grava `Integer` no `T = String`. Cada variável aparece em apenas um parâmetro; a ligação pelo bound escapa da contagem.

A proteção em [JavaIndex.java:419](/home/hope/Documents/projects/uira-construct-fix/prototype/src/uirac/JavaIndex.java:419) ainda não cobre essas relações.

A fábrica retornando `C` cru **não** passou como `C[String]`: confirmou U0202. Revisão somente; nenhum arquivo alterado.