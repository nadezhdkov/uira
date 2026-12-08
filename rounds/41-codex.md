Blocking findings from static review:

1. **Default methods bypass implementation checks.** [JavaIndex.java:168](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/JavaIndex.java:168) excludes defaults entirely, so a Uira method with the same JVM descriptor can override one without `override` or nullness validation. A default promising `@NonNull String` can therefore be replaced by a Uira method returning `?String` and `null`. Two unrelated defaults with the same descriptor also go unchecked, allowing `IncompatibleClassChangeError` on invocation. **Missing tests:** a nullable implementation replacing a non-null default; conflicting defaults.

2. **Inherited contracts are discarded by descriptor deduplication.** [JavaIndex.java:171](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/JavaIndex.java:171) keeps only the first declaration. For `C extends A, B`, where both declare `String get()` but only B promises non-null, listing A first permits an implementation returning null. Nullable parameter obligations likewise depend on traversal order. **Missing test:** identical descriptors with different nullness in two superinterfaces, tested in both orders.

3. **Generic methods evade the unsupported-feature gate.** [Checker.java:371](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/Checker.java:371) relies on `generic()`, which detects class type variables, not method-local ones. An interface declaring `<T> T get()` can accept an erased Uira `Object` implementation returning a String; Java requesting an Integer then fails with `ClassCastException`. **Missing test:** reject a method-generic interface with U0901, including through a child interface.

4. **Exact descriptors do not establish compatible generic signatures.** [Checker.java:392](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/Checker.java:392) compares erasure and top-level nullness only. Java `List<String> get()` and Uira `MutList[Int]` have identical descriptors and pass, although a Java caller reading a String receives an Integer. Parameter mismatches can similarly corrupt mutable collections. **Missing tests:** incompatible collection element types in callback parameters and returns.

Non-blocking:

5. **Subclass matching is included in the “exact” overload pass.** [Checker.java:1747](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/Checker.java:1747) can make previously accepted calls ambiguous—for example, overloads accepting Object and Runnable when passed a Uira Runnable implementation. This contradicts ADR 0016’s stated ordering. **Missing test:** overload selection with a program class and competing supertype parameters.

6. **Defaults implementing inherited abstract methods remain obligations.** The abstract-method traversal does not suppress an ancestor declaration when a child supplies a default. Valid implementations are rejected with U0232. **Missing test:** `B extends A` supplies a default for A’s abstract method; Uira implements B without that method.

I did not find a direct null-entry bypass: the existing emitter guard covers inherited Uira method bodies too. Exact descriptor rejection prevents missing covariant bridges, though it rejects otherwise valid covariant implementations. The verifier’s `sub` traversal accounts for recorded Java interfaces through Uira superclasses.

No files changed; findings were not execution-tested.