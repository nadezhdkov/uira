Java 25 is a defensible **provisional choice**, not a conclusion this experiment proves. Review below is source-based; sandbox restrictions prevented executable probes.

1. **[BLOCKS] Fix accepted programs that emit invalid bytecode.** With `package demo`:

   ```text
   fn f() -> ?String {
       let x: ?String = null
       return x
   }
   fn g(s: ?String) -> Bool { return null == s }
   ```

   `f` passes checking, but `Ir.Let` retains only the initializer type: `NULL` selects `istore` after `aconst_null`. `g` selects `if_icmp*` because the left operand is `NULL`, despite both stack operands being references. Both violate verifier typing. Preserve the local’s declared type and classify null as a reference consistently.

2. **[BLOCKS] Fix interface invocation and inaccessible declaring owners.** Given Java `public interface I { static int n() { return 1; } }`, Uira `return I.n()` emits `invokestatic(..., false)`: the constant-pool reference incorrectly identifies a class method. Separately, `public Child extends package-private Base`, with public `Base.n()`, resolves to inaccessible `Base`; emitting that owner can produce `IllegalAccessError` although Java can call `child.n()`. Check class/module accessibility and choose legal symbolic owners. Public-only filtering also rejects legitimate same-package package-private/protected access.

3. **[BLOCKS] Replace broad soundness claims with adversarial regressions.** Several suggested holes are **not demonstrated**: shadowing is rejected with U0206; explicitly declaring `let x: String = nullableValue` invokes `assign`; conditions execute once; emitted receivers precede arguments, and operands evaluate left-to-right. Entry checks and checked-result checks appear structurally correct. `+`/`-` use exact arithmetic.

   However, test nested returning branches, branch-local slot reuse across reference/primitive types, receiver/argument side-effect ordering, ignored checked results, subtraction overflow, and non-first parameter entry checks. `endsInReturn` misses recursively terminating conditionals, producing unreachable jumps; that alone does not establish invalid frames. Branch slots are reused, but post-branch allocation advances beyond both branches. Neither deserves an invented failure claim.

4. **[BLOCKS] Repair misleading test evidence and ADR wording.** The two message assertions pass vacuously when nothing throws; earlier `throwsA` checks catch missing exceptions, but these checks independently disappear and no fixed count is enforced. `UIRA_BLESS` writes the actual IR before comparing it, making that comparison tautological—even `UIRA_BLESS=0` enables it. The golden run’s exit status is ignored. `NumberFormatException` does not test **checked** exceptions. Greetings contains **13**, not 15 functions; `roundtrip` supplies a directory, not a separately built jar.

5. **[NON-BLOCKING, but required before finalizing the language decision] Expand the comparison and index probes.** Foreign `java.home` is explicitly supplied; don’t claim it silently reads the host. Prove provenance with differing class versions/members. Package-to-module lookup ignores exports and readability. Classpath duplicates correctly use first-root order, but roots also precede platform classes. Full-descriptor deduplication makes covariant bridges ambiguous; breadth-first traversal is not Java’s most-specific default-method resolution and inherits interface statics incorrectly. Varargs are effectively omitted with arrays.

   Unmeasured factors that could reverse the pick: Rust frontend productivity/crate coverage, Kotlin interoperability, generic/type-annotation interpretation, target-classpath hierarchy resolution for frames, indexing scale, and offline Gradle deployment. “One artifact” conflicts with the baseline-compatible adapter requirement; Kotlin’s compiler adds more than class-file functionality.

BLOCKING