**BLOCKING**

- **Wildcard-only matches reject nullable enums.** [Checker.java:1188](/home/hope/Documents/projects/uira-options/prototype/src/uirac/Checker.java:1188) routes nullable enums to `optMatch` only when an explicit option pattern exists. Consequently:
  ```uira
  enum E { A B }
  fn f(x: ?E) -> Int {
      return match x { _ => 7 }
  }
  ```
  produces U0304, whereas the equivalent `?String` match succeeds. `_` should exhaustively cover any `?T`. Route wildcard-only nullable-enum matches through `optMatch` and add a regression case.

**NON-BLOCKING**

- **`expect` takes precedence over user methods on nullable receivers.** [Checker.java:1370](/home/hope/Documents/projects/uira-options/prototype/src/uirac/Checker.java:1370) intercepts the name before method lookup. For `x: ?C`, `x.expect("msg")` unwraps to `C`; after narrowing to `C`, the same syntax resolves to the actual method. This fits a nullable-only intrinsic, but deserves explicit documentation and a collision test.
- **Mixed Int/Long branches are rejected**, even with an expected `Long` result. `joinArms` requires matching primitive types and inserts no widening. Consistent with the documented “one type” rule; add a test to make that deliberate.
- **Regression coverage is thin for verifier proof isolation and side effects.** Add direct IR tests for narrowing after `IfExpr`, across nested `LetIn`, and after reassignment; add counter-based runtime tests for single evaluation and lazy fallback.

No additional concrete defects found in slot allocation, narrowing, pattern-name disambiguation, duplicate/exhaustive arms, or parsing. `some`/`none` remain contextual patterns; qualified enum patterns remain distinguishable.

Read-only, in-memory probes using existing build artifacts passed JVM verification for enum/null/Long/Unit branches, nested `??`, and next-line `else`. A counter probe combining option matches, `??`, loops, and later Long locals returned the expected **5**, confirming single evaluation and skipped fallbacks in that case. No files written.