**BLOCKING**

1. **Match joins bypass list invariance.** [Checker.java:1124](/home/hope/Documents/projects/uira-arrays/prototype/src/uirac/Checker.java:1124) joins references by `cls()` alone, retaining the first arm’s arguments. Consequently:
   ```uira
   enum E { A B }
   fn f(e: E) -> Int {
       let xs = match e {
           E.A => [1]
           E.B => ["oops"]
       }
       return xs.get(0)
   }
   ```
   is accepted as `[Int]`; selecting `B` reaches an invalid `Integer` checkcast. This also bypasses `[Sub]`/`[Super]` invariance, nested-list invariance, and raw-to-typed rejection when a raw Java list occurs in a later arm. [IrVerifier.accepts](/home/hope/Documents/projects/uira-arrays/prototype/src/uirac/IrVerifier.java:238) likewise ignores arguments, so it provides no backstop. Require equal arguments when joining references and enforce them in verification.

2. **Nullable lists cannot use null guards.** [Checker.java:1162](/home/hope/Documents/projects/uira-arrays/prototype/src/uirac/Checker.java:1162) rejects equality whenever either operand is a list, including `xs == null` and `xs != null`. Thus `fn f(xs: ?[Int])` cannot use the advertised guard-and-narrow pattern before `get` or iteration. Exempt null comparisons from the list-equality prohibition. `withNullable` itself correctly preserves arguments.

3. **Read-only lists pass unchecked to mutating Java APIs.** [Checker.java:665](/home/hope/Documents/projects/uira-arrays/prototype/src/uirac/Checker.java:665) permits `[T]` wherever the destination is raw `List`; [sameShape](/home/hope/Documents/projects/uira-arrays/prototype/src/uirac/Checker.java:1334) permits that overload selection too. For example, `Collections.reverse(xs)` accepts a list literal and then throws `UnsupportedOperationException` for a multi-element list. Java-backed mutable lists entering through Java-callable Uira parameters can instead actually be modified. This leaves the mutation boundary identified in [ADR 0006](/home/hope/Documents/projects/uira-arrays/docs/decisions/0006-collections.md) unenforced. Require a mutation-capable argument or an explicit copy for unknown Java collection parameters.

**NON-BLOCKING**

- **Cast failures follow the existing exception policy.** [Ir.Cast emission](/home/hope/Documents/projects/uira-arrays/prototype/src/uirac/Emitter.java:530) uses an ordinary `checkcast`. A Java caller supplying the wrong element type receives `ClassCastException`; a failure escaping generated Uira `main` is reported as a panic by its catch-all handler. This is consistent with ADR 0001’s “never wrapped automatically” policy, rather than a separate panic-conversion regression. The accepted Uira-only mismatch in finding 1 remains a blocker.

- **Element null checks are present on both read paths.** `get` and iterator `next` mark their results checked, causing `Boundary.nonNull` to execute before casting/unboxing. Java-provided null elements therefore produce `BoundaryViolation`, including inner-list elements when subsequently read. Ordinary raw Java returns cannot be directly assigned to `[T]`; the match loophole above defeats that protection.

- **No slot/control-flow defect found by inspection.** The hidden iterator reserves one slot; the element reserves `elem.width()`, including two for `Long`; body allocation propagates outward. Nested loops use the emitter’s loop-target stack. `continue` rechecks `hasNext`, `break` exits the correct loop, and `return` uses the element’s proper JVM return instruction.

- **Literal typing is first-element inference, not a general join.** Enum variants carry their enum type; records and nested lists retain their types. `[1L, 2]` widens and boxes both as `Long`; `[1, 2L]` is rejected, as documented. Direct assignments reject both `[Sub] → [Super]` and the reverse.

- **Evaluation, display, and parsing look consistent.** Builder calls evaluate elements left-to-right; iteration evaluates its collection once. `Ty.show` renders `?[T]` correctly. Expression and type parsing provide separate contexts for `[`, with nesting and trailing literal commas supported. No additional `equals`/`==` regression or Java-overload regression found beyond the issues above.

Review was static; I did not run builds or tests, and wrote no files.