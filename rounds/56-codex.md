**Sim, resta 1 BLOCKING.** Parâmetros do próprio método ainda podem apagar a relação entre o recipiente e o valor:

```java
class C<T> {
    T v;
    public C() {}
    public <U> void put(C<U> dst, U value) {
        dst.v = value;
    }
}
```

`let c = C[String](); c.put(c, 42)` compila **sem diagnóstico**, reproduzido em memória: passa um `Integer` para o campo `T = String`.

Em [JavaIndex.java:418](/home/hope/Documents/projects/uira-construct-fix/prototype/src/uirac/JavaIndex.java:418), a proteção só detecta bounds que mencionam o parâmetro da classe. Aqui, `C<U>` vira `C` cru e `U` vira `Object`. É necessário rejeitar essa assinatura ou preservar e validar a relação entre seus parâmetros.