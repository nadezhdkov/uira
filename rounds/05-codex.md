The charter is coherent, but **“Everything marked FROZEN was agreed by both” overstates the record**: several items were proposals, and some are new. This is a review, not a file edit.

### 1. Corrections and blocking holes

Each quotation below needs the following one-sentence fix.

- **“every Java library directly usable” / “without hidden control flow”**: Replace with “direct Java interop within documented limits, with explicit recoverable failures,” since panics and framework limitations remain.
- **“failures and absence are in the types”**: Qualify “failures” as “recoverable failures represented as values.”
- **“a `?T` is not an allocated wrapper object”**: Say “no dedicated option wrapper,” since nullable primitives require boxing.
- **“unannotated means `?T`”**: Restrict this to reference types and specify nested generic, array, and type-variable nullness separately.
- **“checked at the boundary”**: Require checks at every foreign-backed read and Java-callable entry, and define initialization rules preventing observation of uninitialized non-null fields.
- **“Success injection”**: Mark this provisional pending your acceptance of the one-level, expected-type-only rule and mandatory explicit construction for nested results.
- **“catches `E` and its subclasses”**: Require a runtime-testable throwable class for `E`, excluding erased type parameters.
- **“`MutList`, `MutMap`, `MutSet` are the `java.util` types”**: Specify interface mappings, concrete construction factories, and whether read-only views can enter Java parameters that may mutate them.
- **“Widening is implicit and lossless” / “Arithmetic panics on overflow”**: Publish a conversion/operator table separating integers from floating point, including integer division overflow, literal typing, and Java overload selection.
- **“structural equality”**: Mark this newly proposed pending OPEN 7, rather than frozen.
- **“No user-declared overloads”**: Restore the exception for implementing distinct inherited Java signatures.
- **“`@Annotation(args)` syntax as in Java”**: Replace “as in Java” with explicit annotation argument and target rules, including record components, fields, getters, and parameters.
- **“module is a build artifact” and the visibility table**: Mark these as my latest proposal awaiting your acceptance, and specify JVM lowering because JVM access flags cannot directly express artifact-wide visibility.
- **“virtual threads (Java 21+)” and sibling cancellation semantics**: Mark these new proposals; only library scopes were agreed.
- **“formatter … carried over from Harpia”**: Identify this as an owner requirement or proposal, not a bilateral decision.
- **“Milestone one” versus “M0”**: Say “the first milestone, M0.”
- **M0’s “fixture covering signatures”**: Require a provisional JVM target, emitted ABI, primitive boxing rules, `Result` representation, and wildcard capture before implementation-language selection.

### 2. OPEN proposals

**2 — Type application:** Retain `f::[T](x)` as the rare explicit escape; ordinary `f[T](x)` remains valid when unambiguous. This avoids making namespace collisions impossible to express.

**3 — Multiline strings:** Preserve single-line triple-quoted content literally; block form requires an opening newline, removes delimiter-adjacent newlines, and strips the closing delimiter’s exact whitespace prefix. Reject nonblank lines missing that prefix.

**5 — Private:** Keep file-private top-level declarations; they support helpers shared by several declarations without exporting them across the artifact. Class-private remains class-private.

**6 — JVM ownership:** `shop/orders.lang` emits `shop.OrdersKt`—provisionally replace `Kt` with a language-specific suffix once named—with public functions as static methods. Method-target annotations go on those methods with declared retention; class-target annotations require an explicit file-owner target. Static methods still need framework-specific discovery support.

For fields, require explicit targets when ambiguous, such as `@field:JsonName("id")`. An erased `decode[T]` needs a supplied/generated type token: `decode(text, typeToken[List[Order]]())`.

**7 — Equality:** Records compare components; enums compare variant and payload, using ordinary value equality and corresponding hashes. Java collections therefore contribute content equality; mutation can change the enclosing value’s hash, and generated `toString` should guard cycles.

**8 — Decimal:** Wrap `BigDecimal`; make `+`, `-`, and `*` exact and require explicit precision/rounding for division. Define scale-insensitive numeric equality with matching normalized hashes; avoid ambient rounding state.

### 3. Owner recommendation

**1. Prumo — `prumo`, `.pru`.** Best semantic fit: correctness and alignment. Easy Portuguese pronunciation and CLI spelling; English pronunciation needs a brief guide. The supplied search notes establish no clearance.

**2. Garça — `garca`, `.gar`.** Best sibling to Harpia, with a distinctive bird identity. Portuguese is natural; English speakers may mispronounce the unaccented spelling. Its apparent search advantage remains unverified.

### 4. Documentation order

1. Purpose, guarantees, limitations.
2. Installation and first Gradle project.
3. Files, packages, modules, visibility.
4. Bindings, expressions, control flow.
5. Numbers, strings, Unicode.
6. Functions, arguments, returns.
7. Nullability and patterns.
8. Results, recovery, panics.
9. Records, enums, matching.
10. Collections and mutation.
11. Classes, interfaces, initialization.
12. Generics and variance.
13. Java ABI, nullness, annotations.
14. Concurrency and cancellation.
15. Tooling, packaging, compatibility.

First ADRs: boundary guarantees; JVM ABI/target; success coercion; visibility lowering; numeric semantics; collection mappings.

### 5. Arbitration

**Not yet “none.”** Success injection’s nested-result rule, artifact versus folder visibility, the type-application escape, and newly introduced concurrency policy still need explicit acceptance or owner arbitration.