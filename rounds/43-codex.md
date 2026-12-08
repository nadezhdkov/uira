Round 42’s four blockers and the varargs subtype issue are resolved in the inspected code; regression tests cover those cases.

**BLOCKING remains:**

- **Generated accessors bypass Java contracts.** The unified loop examines only `c.methods`, excluding public-field accessors. A Java default `@NonNull String getName()` can be overridden silently by the generated getter for Uira `pub var name ?String`, returning null. [Checker.java:1229](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/Checker.java:1229)  
  **Missing test:** nullable public field colliding with a non-null Java default getter, including an inherited field.

- **Nested generic return types escape U0901.** Generic detection recognizes a return type variable only when it is the entire result; it misses `List<T>`. Thus `interface Source<T> { List<T> get(); }` can accept an erased Uira implementation returning raw List with incompatible elements, causing `ClassCastException` in a typed Java caller. [JavaIndex.java:382](/home/hope/Documents/projects/uira-lambdas/prototype/src/uirac/JavaIndex.java:382)  
  **Missing test:** reject a class type variable nested in a return type, directly and through a specialized child interface.

Static review only; no files changed or tests executed.