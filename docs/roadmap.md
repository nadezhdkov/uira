# Roadmap

Milestones are in [CHARTER.md](../CHARTER.md), section 5. Status:

| | Content | Status |
| --- | ------- | ------ |
| M0 | The first milestone: an interop experiment, then the compiler's language | done (Java 25, [ADR 0010](decisions/0010-compiler-language.md)) |
| M1 | Executable core | gate passes (item 15); several syntax choices still wait for the owner, see the changelogs |
| M2 | Close the boundary | **closed as built** by [ADR 0021](decisions/0021-leave-java-interop.md) (accepted): items 17 to 23 are done and frozen, item 24 dropped; was in progress: plan and gate (`make m2`) in [the M2 plan](#m2-plan); items 20 to 24 cut to the sound subset by [ADR 0015](decisions/0015-independent-language.md) |
| M3 | Uira core | not started; first the new syntax ([proposals](proposals/README.md), [ADR 0022](decisions/0022-minimal-syntax-grammar.md) accepted, fixtures in `tests/syntax/`) and removing the Java boundary: generics, nested `match`, inference, own collections, `uira` CLI, formatter |
| M4 | Runtime and standard library | not started: IO, text, time, JSON, scopes, tasks, channels |
| M5 | Distribution | not started: packages, published JARs, editor support |
| M6 | v1.0 | not started |

## M1 plan (from round 14, [ADR 0012](decisions/0012-annotations.md))

The prototype is **evolved, not thrown away**: its class-file reading and writing, fixtures and golden tests stay; its single-file
assumptions are replaced. Every PR carries positive tests, one negative test per diagnostic, Java interop coverage, docs and the existing
checks; parser changes carry truncation tests (cut every program at every character: no crash, no hang).

| # | PR | Notes |
|---|---|---|
| 1 | Feature and operator matrix, annotation decision, executable acceptance corpus | in review ([matrix](language/m1-matrix.md), [corpus](../tests/m1/README.md)) |
| 2 | **Multi-file symbol collection, signatures and name resolution** | in review: forward references, mutual recursion across files, owner collisions, visibility ([prototype](../prototype/README.md)) |
| 3 | Checked IR separate from emission | in review: the IR was already separate; adds an IR verifier (`IrVerifier`, U0999) |
| 4 | Dependency-free runtime (`uira-runtime`) | done: [`runtime/`](../runtime/README.md), `Panic.exit`, checked `Int` through `Ints`, `println`/`print`, `fn main()`; the first corpus case runs |
| 5 | Integer operations and conversions | done: `Int` `+ - * / %` checked, `+% -% *%` wrapping, unary `-`, `&& \|\| !`, string interpolation and text blocks, `==` on text compares content. `Long` came in item 12 |
| 6 | Control flow and definite assignment | done: `var`, assignment, `while`, `for i in a..b`, `break`, `continue`, `var x T` assigned later with definite assignment; narrowing is forgotten when a name is assigned |
| 7 | Records | done: `record P(x Int, ...)`, `P(1, 2)` without `new`, `p.x`, structural `==`, `toString` as Java's, real Java records (pattern matching, reflection, nullness markers, a null guard in the constructor). No `Map` key use yet (needs generics), no `copy`/destructuring |
| 8 | Sealed enums with data and exhaustive `match` | done: `enum` with payloads, `Shape.Circle(2)` / `Shape.Empty`, `match` as an expression with exhaustiveness (U0212), sealed classes Java can `switch` over exhaustively. Patterns are one level (binders or `_`); `if`-expressions, arrays and `for x in xs` of the corpus case are later |
| 9a | Classes, constructors and methods | done: final by default, `open`, `init`, fields, methods, `override`, definite initialization, visibility, Java calls |
| 9b | Interfaces | done: `interface` with abstract methods, `class C : Base, I1, I2`, Java interop both ways; the corpus case `classes` passes. Default methods, interface inheritance and Java interfaces come later |
| 10 | Annotation foundation | done: Java annotations on classes, interfaces, records, fields, methods, `init`, parameters and record components: resolution, `@Target`, `@Retention`, values (Int, Bool, String, enum constants, arrays), record propagation. Class literals, nested and repeated annotations, type-use annotations, `@field:` selectors and compiler attributes are U0901 |
| 11 | CLI and the M1 gate | done: `uirac build / check / run`, the corpus runner for `ok` and `bad` cases, `make m1`. **The gate is not passed**: positive corpus cases still need features outside plan items 1 to 11 (see [the M1 gate](../tests/m1/README.md#status-of-the-gate)); all 18 negative cases pass |
| 12 | `Long` | done: `Long` and `5L` literals, implicit widening `Int` to `Long` (let, assignment, return, arguments, operands), checked and wrapping operators, comparisons, `uira.rt.Longs`; the corpus case `arithmetic` passes. `Long` fields and record or enum components, `?Long`, and conversions are U0901 |
| 13 | Lists `[T]` | done: the type `[T]` (a read-only `java.util.List`, ADR 0006), literals `[a, b]`, `for x in xs`, `get`, `size`, `isEmpty`; `Int`, `Bool` and `Long` elements are boxed; the corpus cases `panic_index` and `multifile` pass. Empty literals, `[?T]`, `==` on lists, other methods and `xs[i]` are U0202 or U0901 |
| 14 | Optionals and `if` as a value | done: `if c { a } else { b }` as an expression (`else if` chains), `a ?? b`, `x.expect("message")`, `match` on a `?T` with `some(x)` / `none` / `_`; the corpus cases `optionals`, `panic_expect` and `enums_match` pass. Nested patterns and `?Int` stay out |
| 15 | Generic Java collections | done: `MutList[T]`, `MutMap[K, V]`, `MutSet[T]` (types and constructors `MutList[String]()`), the type arguments substitute the Java class's type parameters in parameters and results (`put(K, V)`, `get` gives `?V`), `for x in` over a `MutList`, the stubs that ship with the compiler (`java.base.stub`); the corpus cases `records` and `interop_java` pass. **With it the M1 gate passes** (14 of 14 positive, 18 of 18 negative cases); that the milestone is done is for the owner to say |

## M2 plan

M2 acceptance (CHARTER 5, draft 3): a sound, documented interop subset; adversarial Java fixtures cannot put null into `T`, through mutable aliases, arrays, callbacks or generic reads; what is not supported fails with a clear error. Items 20 to 24 are the minimum that keeps the promise; Java corner cases (complex wildcards, inheriting any Java class, reflection frameworks) are out.
(Removed 2026-12-16, ADR 0021: `make m2` and `tests/m2` no longer exist.) The gate was `make m2`: the programs in `tests/m2` call the hostile library `fixtures/java-lib/fx` (with its stub `fixtures/stubs/fx.stub`) and must
behave as the fixtures README said (both removed with the fixtures). It fails while any case is pending. M1 syntax stays as it is (the owner kept it on 2026-12-08).

| # | Content | Status |
| - | ------- | ------ |
| 16 | M2 plan, the corpus and the gate | done ([#29](https://github.com/nadezhdkov/uira/pull/29)) |
| 17 | Nullness from the class files: `@NonNull` / `@Nullable` (the fixtures', JSpecify, JetBrains, `javax.annotation`) on returns, parameters and fields; conflicting contracts are U0401; a `@NonNull` return is checked | done ([#30](https://github.com/nadezhdkov/uira/pull/30)): returns and parameters (fields and type arguments in 18, arrays in 19); cases `unannotated`, `lying_return`, `contradictory_annotations`, `stub_vs_annotation` |
| 18 | Stub type paths (`return<0>`, `return[]`, `param 1<0>`), Java generic signatures for returns and parameters (`List<String>` is a typed collection), public fields (`?T`), static fields | done: contracts on type paths (`<i>`, `[]`, `?`, checked against the class file's generic signature), `field`/`type`, `override`; `List<String>` is `MutList[String]` when every type argument is an exact class type (a wildcard or type variable keeps the raw type); annotations on type arguments (`List<@Nullable String>`); static and instance field reads; cases `null_list_element`, `public_field` ([#31](https://github.com/nadezhdkov/uira/pull/31)) |
| 19 | Java arrays `T[]`: element reads checked, boxed elements, varargs | in review ([ADR 0014](decisions/0014-java-arrays.md)): `Array[T]` with `get`/`set`/`size`/`for`, every non-null element read checked, `int[]`/`long[]`/`boolean[]`, boxed `Integer[]`, nested arrays, `return[] nullable`, varargs packed into a non-null array; cases `null_array_element`, `boxed_array`, `varargs`. Creating arrays from Uira, `char[]` and `byte[]` are not done |
| 20 | Implementing Java interfaces: parameters checked on entry | done ([ADR 0016](decisions/0016-implementing-java-interfaces.md)): `class C : Callbacks.Handler`, nested Java names `Outer.Inner`, every abstract method (superinterfaces included) needs an `override` with Java's descriptor, a parameter Java declares nullable is `?T`, a program class passes as its Java interface; case `callback_null_argument` |
| 20b | Lambdas and generic functional interfaces (`Supplier`, `Function`, `Runnable`), exceptions through callbacks | done ([ADR 0018](decisions/0018-lambdas.md)): lambdas for Java functional interfaces, generic ones when the Java parameter gives exact type arguments, exceptions pass through unchanged. Wildcards, type variables and inherited generic methods are U0901 |
| 21 | Generic reads: Java generic classes (`Hostile.Box[String]()`), type-variable returns checked, bridges and default methods, `Optional` | done ([ADR 0019](decisions/0019-java-construction.md)): Java classes are constructed (generic ones with explicit type arguments), type-variable returns are checked, a `@NonNull Optional` that is null panics, an inherited default from a generic interface reads as `?T`. Methods with type parameters of their own and `?T` arguments stay U0901 |
| 22 | `Result`, `!T`, `?` and `fail` (ADR 0003) | done ([ADR 0003](decisions/0003-results-and-success-injection.md), "As implemented"): `!T` / `Result[T, E]`, success injection, `return fail(x)`, `e?`, `match` on a `Result`; case `result_question` passes (`try[E]` and its case `try_checked` were removed on 2026-12-16). A `main` returning a `Result` and `Signature` generics are not done |
| 23 | Construction safety: a Java superclass constructor that calls an override, deserialization, `this` escape | done ([ADR 0020](decisions/0020-extending-java-classes.md)): a class can extend a Java class; reads of its non-null fields in methods are checked; `Serializable` classes too; `constructor_escape` passes (M2 corpus 13 of 13). Protected members and generic superclasses are not done |
| 24 | The gate passes; the review of the whole guarantee against ADR 0001 | not started |

The order follows the dependencies (the stub format and Java signatures first, arrays and callbacks on top). A PR may be split, as 9 was.

## M0 tasks

| # | Task | Status |
| - | ---- | ------ |
| 1 | Freeze the provisional ABI | done ([ADR 0002](decisions/0002-jvm-target-and-abi.md)) |
| 2 | Adversarial Java fixtures | done; removed with the fixtures (ADR 0021) |
| 3 | Sketch versioned stubs | done ([ADR 0008](decisions/0008-stubs.md), not frozen) |
| 4 | Compare bytecode tooling with tiny emitters | done ([ADR 0009](decisions/0009-bytecode-emitter.md)) |
| 5 | Minimal round trip: source, typed IR, bytecode, Java; choose the compiler's language | done ([ADR 0010](decisions/0010-compiler-language.md), [`prototype/`](../prototype/README.md)) |

## Conditional work from ADR 0011

Derived JSON codecs (an M3 experiment, in v1 only if it passes its adversarial tests), `uira run file.uira` (after M2), the first five
`uira.std` modules.

## After v1 (not scheduled)

Persistent collections, a Gson-like `decode[T]` built on annotations, mutex wrappers, a public package registry. Tuples and extension
functions are scheduled after generics and lambdas (M3 or later); channels, the formatter, the language server and the package system
are in M3 to M5. See the charter.
