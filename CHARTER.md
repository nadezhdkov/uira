# Charter (draft 2)

Working name: **Uira** (from Tupi *uirá*, "bird"; chosen by the owner, see `NAMES.md`). Status: written by
Claude after five rounds with Codex (`rounds/`). Only the M0 prototype compiler exists (`prototype/`). Decisions are **agreed** by both unless
marked **PROVISIONAL** (proposed by one side, accepted by the other, to be confirmed by M0 or, for success injection, M1) or
**OPEN**. The formatter and the ADR habit come from the owner's other language, Harpia.

## 1. Vision

A small language for the JVM for backend services. A programmer who knows Java can read it in a day; a team can
write a service with it without null surprises, with recoverable failures as values, and with direct Java interop
within documented limits.

**Promise (one sentence):** non-null means non-null, recoverable failures are values, and Java libraries remain
directly usable within documented limits. (Panics, reflection and framework magic stay outside the promise of *avoiding* them; a panic still keeps its identity
and stack trace, and boundary checks still run.)

Design budgets, as pressure rather than guarantees: the normative core fits in about 40 pages, at most about 35
keywords, one preferred way to write each common thing.

It is not a Kotlin clone. Where it looks like Kotlin it is because the JVM asks for it. The difference is what the
types promise at the Java boundary, and that absence and recoverable failures are in the types, not in conventions.

## 1b. What we take from Kof, and what we do not

Kof (github.com/KofLang/Kof4j) states its identity in a few lines, a principle list and a pipeline diagram. We copy the
*form*: one paragraph of identity, a short list of principles, honest status.

Taken:
- **Human first.** A declaration says the intention without ceremony: `record User(name: String, email: String)` is the
  whole class. Less code must not mean less capability.
- **Compile directly.** No Java source and no `javac` in between: source, checker, own IR, bytecode. A small typed IR
  (calls, checks, catches, returns) exists from M0; it is not speculative multi-backend infrastructure. Direct
  emission and an owned frontend are architecture, not proof of safety.
- **No needless magic** (our reading of Kof's spirit, not a quotation): an abstraction is good if it removes real
  complexity, bad if it only hides it.
- **Errors found at compile time** where statically detectable (boundary checks deliberately fail at run time), and a language that does not change meaning between tools.

Not taken, on purpose:
- **Several backends** (JVM, native, script, web). One backend until the language is proven; the IR is designed so a
  second backend is possible, not promised.
- **"The platform solves HTTP, ORM, DI and serialization."** Uira defers integrated HTTP, ORM, DI and serialization to
  keep v1 small; it uses the Java ecosystem for them, and optional ecosystem adapters remain possible. The language
  makes the *boundary* safe and short.
- **"Drastically reduce complexity"** as a claim. Our promises are the three in section 1, each testable.

Principles of Uira, in the same spirit: smaller than Java, no hidden null, recoverable failures as explicit values, one preferred way,
every Java boundary visible in the types.

## 2. Principle

**Java compatibility without weakening our own type guarantees.** When Java's semantics conflict with ours, our
guarantees survive and the friction is explicit, visible in the code at the boundary.

## 3. Frozen decisions

### Null and the Java boundary (F1)
- `T` is never null in our code; `?T` is a `T` or `none`. No implicit conversion from `?T` to `T`.
- On the JVM a `?T` of a reference type is the reference itself, with no option wrapper; a `?Int` is boxed.
- Java return types of reference types: unannotated means `?T`. The nullness of type arguments, arrays and type
  variables is specified separately (ADR 0001). Recognised nullness annotations (JSpecify, JetBrains and others) and
  **stub files** shipped with the compiler refine them. Stubs are versioned with the library they describe; two
  contracts that disagree are a diagnostic.
- Annotations and stubs are compile-time contracts. Values arriving from Java as `T` are **checked at every
  foreign-backed read and every Java-callable entry** (returns, fields, callbacks, array and generic reads); a broken
  contract panics there and never puts null into `T`. Initialization rules keep an uninitialized non-null field from
  being observed (a constructor must set every non-null field before `self` escapes).
- Parameters: `T` for non-null and unknown parameters; `?T` is accepted only where the Java parameter is declared
  nullable.
- `x.expect("why")` turns `?T` into `T` or panics with the reason.
- Patterns: `some(x)` and `none`. A `?T` is not an allocated wrapper object.

### Errors (F1)
- Java exceptions are not wrapped automatically. An exception that escapes is a panic: it keeps its identity and
  stack trace. There are no `throws` clauses and no checked-exception effects.
- `try[E] expr` evaluates `expr` and catches `E` and its subclasses, giving `Result[T, E]`; other exceptions
  propagate. `E` must be a throwable class testable at run time (not an erased type parameter). Write `(try[E] expr)?` to catch and propagate; postfix `?` binds tighter than prefix `try`.
- `Result[T, E]` is the foundation; `!T` is shorthand for `Result[T, Throwable]`. `?` on a result propagates when the
  error type is a subtype of the function's error type. No implicit error conversions.
- **Success injection (PROVISIONAL, confirmed in M1):** at return, tail and argument positions, where a `Result[T, E]` is expected, a `T` is
  accepted and wrapped once. Ordinary assignability is tried first; nothing is wrapped recursively; when the success
  payload is itself a `Result`, write `Result.Ok(...)`. `fail(e)` builds the error. `T` to `?T` is ordinary widening.
- `return` is an expression of bottom type and `??` is lazy: `let id = s.toLongOrNull() ?? return fail(...)`.

### Collections (F2)
- `[T]` / `List[T]`, `Map[K, V]`, `Set[T]` are **read-only views**, not immutable snapshots.
- `MutList`, `MutMap`, `MutSet` are the `java.util` types (`List`, `Map`, `Set` interfaces, with `ArrayList`, `LinkedHashMap`,
  `LinkedHashSet` as the default factories): no conversion on Java calls. `let` fixes the binding only. Whether a
  read-only view may be passed to a Java parameter that mutates it is decided in ADR 0006.
- Builders produce read-only results without claiming deep immutability. Boundary element checks stay necessary.
- Persistent collections are a future library, not the default.

### Interop first (F3)
- Milestone one is bidirectional interop: our code calls Java and Java calls ours. The compiler's implementation
  language is chosen after that experiment (candidates: Kotlin, Java, Rust).
- We guarantee predictable mappings and explicit adapters, not identical ergonomics in both directions.

### Numbers and text
- `Int` is 32-bit; `Long`, `Short`, `Byte` map exactly to the JVM primitives; `Char` is a UTF-16 unit and exists
  for interop. `Float` and `Double`. `Decimal` is a library type.
- Widening is implicit and lossless; narrowing is checked. A conversion and operator table (integers apart from
  floating point, literal typing, integer division overflow, Java overload selection) is ADR 0005. Integer arithmetic panics on overflow; `+%`, `-%`, `*%` wrap at
  every integer width. Integer division by zero always panics; floating point follows IEEE 754 (no panic).
- `String` keeps Java's UTF-16 storage (no conversion crossing the boundary). Iteration and `.chars()` give `Rune`,
  a Unicode scalar value; an unpaired surrogate gives U+FFFD, with a strict decoder that returns an error. Passing a
  `Rune` to a Java `char` is a checked conversion. Graphemes are a library.
- Strings: `"hello {name}"` interpolates; `\{` escapes; `r"..."` is raw; `"""..."""` is multi-line and
  interpolated; `r"""..."""` is multi-line and raw. Multi-line indentation rules are in section 6.

### Types and data
- Braces; a newline ends a complete statement unless inside parentheses or brackets, or after a token that needs
  continuation (binary operators go at the end of the line). No semicolons.
- `let` immutable binding, `var` mutable. Local type inference.
- `record` (components public and read-only; equality compares components and enums compare variant and payload,
  with matching hashes: a Java collection inside contributes content equality, so mutating it changes the hash, and
  generated `toString` guards against cycles; ordinary JVM objects, no promise of flat storage).
- `enum` with data: a closed sum type, exhaustive `match`; payloadless variants take no parentheses. Variants are
  qualified, or imported explicitly; no contextual lookup in v1.
- `interface`, `class` (final by default, `open` explicit; mutable fields; explicit constructors; annotation
  placement). A framework's no-arg-constructor needs are met by explicit constructors; there is no `lateinit`.
- Generics use JVM erasure, no reified generics in v1; declaration-site variance `out` / `in`; mutable collections are
  invariant; Java wildcards are imported as projections.
- Types in brackets: `List[T]`, `Map[K, V]`; `[T]` is sugar for a read-only list. A bracket application in an
  expression (`f[Int](x)` or `xs[i](x)`) is a neutral node that the checker resolves; an ambiguous one is an error and
  parentheses force the value reading. The explicit type-application spelling for real collisions is `f::[T](x)`.
- Named and default arguments for our functions (defaults evaluate at call time when omitted). No user-declared
  overloads, except the distinct inherited Java signatures a class needs to implement; Java overloads are called
  positionally.
- No implicit tuples in `match` arms; tuple types, expressions and destructuring are deferred (records instead).
- Extension functions are deferred.
- `@Annotation(args)` with explicit targets when ambiguous (`@field:Name("id")`, on record components, getters,
  parameters). Framework discovery is not automatic. A file `orders.uira` in package `shop` emits the class
  `shop.OrdersFile` with public functions as static methods; method-target annotations go on those methods; class-target
  annotations need an explicit file-owner target. Frameworks that need instance methods use a class.

### Visibility
- Two words: `pub` and `private`.
- A **module is a build artifact** (compilation unit), not a package folder, so moving a file between packages does
  not change who can access it. Packages are namespaces. **PROVISIONAL:** the JVM cannot enforce artifact-wide
  visibility, so module-internal members are emitted public with a compiler-only marker, and the compiler enforces
  the rule at compile time (ADR 0004).

| Declaration | Default | Explicit |
|---|---|---|
| Top-level declaration | module-internal | `pub`; `private` = file-local |
| Record component | public, read-only | none in v1 |
| Class field | private to its class | `pub` |
| Concrete method | module-internal | `pub` or `private` |
| Interface requirement | public | none |

Visibility is capped by the containing type. Constructors follow concrete methods.

### Concurrency
- Ordinary blocking code on virtual threads (Java 21+, **PROVISIONAL**). No new keywords in v1.
- Structured task scopes are a **library API**: children cannot outlive the scope, a failing child requests
  cancellation of its siblings, scope exit waits for its children, cancellation is cooperative. No promise of race
  freedom: locks, atomics and queues come from Java. Channels and mutex wrappers come later.

### Build and tooling
- A standalone compiler CLI that takes sources and a resolved classpath, plus a thin Gradle plugin. Gradle handles
  dependencies and packaging; no manifest, resolver or Maven plugin of our own in v1.
- A formatter that aligns code automatically, error codes with help text, tests with every feature and short
  decision records (ADRs): carried over from Harpia.

## 4. Non-goals for v1

Persistent collections by default; tuples; extensions; reified generics; macros; user overloads; implicit error
conversions; checked-exception effects; automatic exception wrapping; deep immutability; race-freedom guarantees;
concurrency keywords; native or JS targets; a package manager; an ORM, dependency injection or an integrated web framework; universal framework compatibility; compatibility
with arbitrary Java reflection or bytecode generation.

## 5. Milestones

Before M0 starts: a provisional JVM target, the emitted ABI, primitive boxing rules, the `Result` representation and
wildcard capture are written down (ADRs 0002 and 0003).

First M0 tasks, in order: (1) freeze (done in ADR 0002, provisional) the fixture's provisional ABI (descriptors, generic signatures, nullness, `Result`,
owner names); (2) build adversarial Java fixtures (null returns and elements, callbacks, wildcard capture, exception
identity, constructor callbacks); (3) sketch versioned stubs (method descriptors plus nested type paths, conflicts are
diagnostics); (4) compare bytecode tooling with tiny emitters (verifier-valid classes callable from Java, signatures
and annotations preserved); (5) implement the minimal round trip source -> typed IR -> bytecode -> Java, and record the
implementation-language choice.

| | Content | Acceptance |
|---|---|---|
| M0 | The first milestone: an interop experiment; pick the compiler's language | A Java -> language -> Java fixture covering signatures, nullness, callbacks, exceptions and generics |
| M1 | Executable core | The CLI compiles multi-file programs with control flow, records, enums, classes and checked arithmetic; positive and negative tests pass |
| M2 | Boundary guarantees | Adversarial Java fixtures cannot put null into `T`, through mutable aliases, arrays, callbacks or generic reads |
| M3 | Backend integration | A Gradle-built HTTP service uses a published Java web framework, a database library, annotations and typed recovery; Java tests consume its API |
| M4 | v1 readiness | Published compiler and plugin reproduce that service from a clean checkout; the specification and the conformance suite agree |

## 6. Open questions

1. The name: **Uira** is the working name; the owner decides (see `NAMES.md`).
2. Compiler implementation language (decided by M0).
3. **License of the runtime.** The project is GPL-3.0 for now. `uira-runtime` is linked into every Uira program, so
   plain GPL would make them GPL; decide a linking exception or LGPL for the runtime before it ships.
4. How a Gson-like `decode[T]` gets its type: erasure means a type token (`decode(text, typeToken[List[Order]]())`) or a
   compiler-generated reader per record; decided with annotations in a later ADR.

Settled in round 5 and written into the sections above: explicit type application `f::[T](x)` as the rare escape,
multi-line string indentation, `private` as file-local, the class that holds top-level functions, equality and
`Decimal` (wraps `BigDecimal`, exact `+ - *`, division needs explicit precision and rounding, scale-insensitive
equality).

### Multi-line strings

`"""` strings: a block form begins with a newline after the opening delimiter; the newline next to each delimiter is
removed; the exact whitespace prefix of the closing delimiter is stripped from every line; a non-blank line without
that prefix is an error.
