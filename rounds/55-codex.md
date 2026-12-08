**Sim: 1 BLOCKING.** Construtores com tipo próprio limitado por `T` escapam da checagem:

```java
class C<T> {
    T v;
    public <U extends T> C(U v) { this.v = v; }
}
```

`C[String](42)` compila sem diagnóstico e passa um `Integer` para `T = String` — reproduzido em memória. [JavaIndex.java:443](/home/hope/Documents/projects/uira-construct-fix/prototype/src/uirac/JavaIndex.java:443) registra `U` como `-1`, ignorando `U extends T`; o parâmetro fica como `Object`. É necessário validar essa restrição ou rejeitar o construtor com U0901.