**BLOCKING**

1. **Interface conformance checks only name/arity, allowing incompatible implementations.** [Checker.java:648](/home/hope/Documents/projects/uira-interfaces/prototype/src/uirac/Checker.java:648)

   The implementation loop checks only `impl != null`; the override loop checks against just one superclass/interface method. Confirmed with freshly compiled sources:
   
   - `I.m() -> Int`, superclass `B.m() -> String`, and `class C : B, I {}` compile without diagnostics. Calling `m` through `I` throws `AbstractMethodError`.
   - `I.m() -> Int`, `J.m() -> String`, and `C : I, J` implementing only the `Int` version also compile. Calling through `J` throws `AbstractMethodError`.
   - An inherited `m() -> ?String` satisfies `I.m() -> String`, allowing null into a non-null result.

   Validate the implementation’s full signature, including nullability, against **every** interface obligation, including inherited implementations.

2. **Java implementations can return null through non-null interface methods without a boundary check.** [Checker.java:595](/home/hope/Documents/projects/uira-interfaces/prototype/src/uirac/Checker.java:595)

   Interface calls always set `checked=false`. Confirmed using a Java proxy implementing:
   ```uira
   interface I { fn m() -> String }
   pub fn run(i: I) -> String { return i.m() }
   ```
   When the Java implementation returns null, `run` returns null without `BoundaryViolation`. Non-null reference results from interface dispatch need boundary validation.

**NON-BLOCKING**

- **Interface IR validation misses class-level invariants for empty interfaces.** [IrVerifier.java:30](/home/hope/Documents/projects/uira-interfaces/prototype/src/uirac/IrVerifier.java:30) checks fields/constructors only inside the per-method validator. An interface with zero methods therefore bypasses those checks. Move those checks outside the method loop. Receiver validation also checks the name `this` without requiring its type to match the interface.

Validation used an in-memory build and class loader; no files were written. Duplicate interface declarations produced U0207; repeated implementation (`C : I, I`) loaded successfully; self-extension produced U0230. A branch join between two implementations passed JVM verification and interface dispatch on JDK 25. No crash, hang, or invalid-bytecode failure was reproduced in those probes; Java 21 execution was not tested.