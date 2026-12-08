**BLOCKING**

- **Annotation arrays silently truncate at 65,536 elements.** [Checker.java:90](/home/hope/Documents/projects/uira-annotations/prototype/src/uirac/Checker.java:90) accepts arrays without checking the class-file `u2` length limit. Reproduced with `@Tag(value="x", nums=[…65,536 zeros…])`: compilation succeeds, but Java reflection returns `nums={}`. Reject oversized arrays before emission.

- **Huge integer literals crash the compiler.** [Parser.java:206](/home/hope/Documents/projects/uira-annotations/prototype/src/uirac/Parser.java:206) calls `Long.parseLong` directly for both signed and unsigned annotation values. `@Deprecated(since=99999999999999999999999)` throws an uncaught `NumberFormatException` instead of a diagnostic. The ordinary expression parser already has a checked conversion helper.

- **Nested brackets can overflow the parser stack.** [Parser.java:220](/home/hope/Documents/projects/uira-annotations/prototype/src/uirac/Parser.java:220) recursively accepts arbitrary array nesting before checking its legality. An annotation argument containing 10,000 nested brackets reproducibly throws `StackOverflowError`. Bound nesting or reject nested arrays during parsing.

- **Nested Java annotation types cannot be resolved.** [Checker.java:46](/home/hope/Documents/projects/uira-annotations/prototype/src/uirac/Checker.java:46) converts every dot to `/`, so `@demo.Outer.Inner` searches for `demo/Outer/Inner`, not `demo/Outer$Inner`. Writing the binary name instead fails lexing at `$`. Confirmed with an indexed `demo/Outer$Inner` annotation: neither spelling works.

- **Inaccessible annotation types are accepted.** [Checker.java:53](/home/hope/Documents/projects/uira-annotations/prototype/src/uirac/Checker.java:53) checks existence but not accessibility. An indexed package-private `demo.Hidden` annotation is accepted on a declaration in package `p`, with no diagnostic. Resolution needs an accessibility check before producing annotation IR.

**NON-BLOCKING**

- **Name collisions need an explicit policy and tests.** [Checker.java:47](/home/hope/Documents/projects/uira-annotations/prototype/src/uirac/Checker.java:47) and [Checker.java:122](/home/hope/Documents/projects/uira-annotations/prototype/src/uirac/Checker.java:122) inherit the existing import map’s overwrite behavior. Both `import demo.ann.Tag; class Tag {}` followed by `@Tag("x")`, and imported Java `Level` alongside program `class Level {}` followed by `Level.HIGH`, compile and select the Java types. This is inherited infrastructure, but competing imports also lack the ambiguity diagnostic promised by ADR 0012.

- **Verifier descriptor checks are insufficient.** [IrVerifier.java:67](/home/hope/Documents/projects/uira-annotations/prototype/src/uirac/IrVerifier.java:67) accepts `L;` because it only checks the first and last characters. Reproduced: verification returns no problems, then emission throws `IllegalArgumentException`. Validate annotation and enum descriptors structurally.

- **Oversized annotation strings reach an emitter exception.** A 65,536-character ASCII `since` string passes checking, then emission throws `IllegalArgumentException: string too long`. Diagnose the modified-UTF-8 constant-pool limit before emission.

- **Empty `@Target({})` gets the wrong diagnostic.** [Checker.java:64](/home/hope/Documents/projects/uira-annotations/prototype/src/uirac/Checker.java:64) describes every target set disjoint from declaration targets as `TYPE_USE`. An empty target set should produce an invalid-target diagnostic, not a deferred-type-use explanation.

Read-only probes used existing compiled artifacts and in-memory inputs/emission; no files were written. Existing checks passed: `AnnotCaller` **31/31**, `IrVerifierTest` **89/89**. Missing annotation types, annotations before statements, shallow nested arrays, and supported empty arrays behaved correctly in the probes. No additional retention or record-propagation defect was established.