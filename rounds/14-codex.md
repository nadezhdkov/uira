The split is right. **“Everything becomes RuntimeVisible” is wrong, and “the annotation exists” does not mean the framework works.**

1. **Two mechanisms, one syntax.** Java annotations resolve to annotation interfaces from the classpath: `import org.junit.jupiter.api.Test`, then `@Test`, or fully qualified `@org.junit.jupiter.api.Test`. Compiler attributes resolve exclusively under reserved `uira.compiler`: `@uira.compiler.derive(Json)`, optionally imported. Ambiguous imports are errors; capitalization is not classification. Both use `@Name(args)`, but compiler attributes are consumed during compilation, not emitted as Java annotations. Neither follows an assigned value. Unknown names and unsupported compiler attributes produce named diagnostics; use Uira’s U0901 milestone convention, not Harpia’s E0299 numbering.

2. **The v1 annotation contract must include:**

   - Classes, interfaces, fields, methods, constructors, parameters, record components, type parameters and type uses, including nested generic/array paths. Preserve ADR 0002’s `@field:`, `@getter:`, `@param:` and `@file:` selectors. Explicitly defer package/module annotation declarations if unsupported.
   - Named elements, `value` shorthand, defaults, primitive/String constants, `Foo.class`, enum constants, arrays and nested annotations. Reject null, arbitrary calls, unknown elements and missing required values.
   - `SOURCE`: validate, omit; `CLASS` (also the default): RuntimeInvisible; `RUNTIME`: RuntimeVisible. Parameters and type uses require their respective class-file attributes. Implement repeatable containers and reject illegal duplicates. Read `@Target`, `@Retention`, `@Repeatable`, `@Inherited`; preserve composed annotations for frameworks without inventing compiler semantics. Custom annotation interfaces can remain Java-authored in v1. [JLS annotation rules](https://docs.oracle.com/javase/specs/jls/se25/html/jls-9.html)
   - Record propagation follows each applicable target: component, backing field, implicit accessor, canonical-constructor parameter; type-use annotations follow corresponding types. Explicit accessors and explicit non-compact constructor parameters do **not** automatically inherit component annotations; compact constructors have derived parameters. Differential-test against javac, including these exceptions. [JLS records](https://docs.oracle.com/javase/specs/jls/se21/html/jls-8.html#jls-8.10)

   Demand executable framework tests: JUnit discovers and executes an instance `@Test` method—not a static file function; Jackson honors `@JsonProperty`; JPA needs suitable constructors/access and proxy-compatible classes; Spring needs successful discovery, construction and any requested proxying. A visible `@Entity` alone proves nothing.

3. **Adopt Harpia’s discipline, not its feature inventory.** No `derive(Eq, Hash, Debug)`: records already supply these operations. Keep derived JSON conditional on ADR 0011’s M3 experiment; an attribute is optional syntax, not a prerequisite. Defer `@builder` and `@env/@secret`; first establish ordinary typed loaders returning `Result`. Defer `@tailrec`/`recur`; a later implementation must lower verified self-tail recursion to loops, preserving argument evaluation and cleanup. Use JUnit, not a competing `@test`.

   The secret analogue is an opaque `Secret[T]` wrapper with explicit `expose`, redacted display and no implicit codec. Start narrower if necessary. JVM Strings/GC prevent Harpia-style wiping guarantees; wrappers alone cannot promise compile-time prohibition of every Java logging call.

4. **No user macros or processors in v1.** JSR 269 is not inherently javac-only, but requires a processing environment, language model, rounds and generated-file handling. Uira must implement that machinery or bridge through generated Java stubs; javac-internal processors still will not necessarily work. Emitted annotations alone are insufficient. Micronaut support therefore needs a later generation bridge or Java-authored adapters, not a v1 compatibility claim. [Processor contract](https://docs.oracle.com/en/java/javase/21/docs/api/java.compiler/javax/annotation/processing/Processor.html)

5. **Annotations cannot initialize fields or certify nullness.** Require definite initialization of `T`; reject “Spring will fill it later.” Prefer checked constructor injection. Reflectively populated Jackson/Gson/JPA objects require validated conversion into Uira-owned data. Post-validation mutation destroys that guarantee: snapshot/copy or check reads. Annotation arguments cannot be null; framework behavior is a separate boundary.

For M1, **evolve the prototype selectively**: retain tested class-file plumbing and fixtures; replace single-file assumptions. Amend its README’s throwaway wording.

Every PR includes positive cases, one negative per diagnostic, Java interop coverage, relevant docs/ADR changes, and existing checks; parser changes include truncation tests.

1. Freeze M1’s feature/operator matrix, annotation decision and executable acceptance corpus.
2. **Riskiest:** multi-file symbol collection, signatures and name resolution; test forward references, recursive calls and owner collisions.
3. Separate checked IR from emission; preserve roundtrip goldens and verifier tests.
4. Extract dependency-free runtime; test boundary failures and `Panic`.
5. Complete specified integer operations/conversions; test overflow, division edges and wrapping.
6. Control flow and definite assignment; test loops, exits and merge points.
7. Record emission; test constructors, equality, hashing, display and Java reflection.
8. Sealed data enums and exhaustive matching; test payloads and Java switches.
9. Classes, constructors and methods; test initialization, visibility and Java calls.
10. Annotation foundation: resolution, target/retention checking, parameter/type-use emission and record propagation; reject deferred features explicitly.
11. CLI integration and M1 gate: multi-file compile/run, deterministic diagnostics and Java 21 verification. Complete advanced annotation/framework conformance in M2–M3.

RECOMMEND: Evolve M0, front-load multi-file resolution, ship honest Java annotation metadata, and defer metaprogramming and processor-dependent framework claims.