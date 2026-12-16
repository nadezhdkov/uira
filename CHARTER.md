# Charter (draft 4)

Working name: **Uira** (from Tupi *uirá*, "bird"; chosen by the owner, see `NAMES.md`). Status: draft 4, 2026-12-15. The owner
decided that Uira is **an independent, modern language that runs on the JVM** ([ADR 0015](docs/decisions/0015-independent-language.md)). Draft 4
(**proposed**, [ADR 0021](docs/decisions/0021-leave-java-interop.md)) goes further: Java interop is no longer a goal, the JVM stays the only
backend, and the syntax changes to the minimal syntax of [`docs/proposals/`](docs/proposals/README.md). Where a section below still describes
Java interop or the M1 syntax (`let`, `pub`, `match`, `fn`), it is marked **SUPERSEDED** and stays as the record until its ADR lands. Frozen decisions of sections 3 that the change does not touch
stay as agreed in `rounds/` 1 to 40. Decisions are **agreed** unless marked **PROVISIONAL** or **OPEN**. The formatter and the ADR habit
come from the owner's other language, Harpia.

## 1. Vision

Uira is **the owner's own programming language**: statically typed, fast, modern and small enough to learn quickly, with no null
surprises, recoverable failures as values, and a Go-like concurrency model (blocking-style code on lightweight tasks, channels,
structured lifetimes). It runs on the JVM, and Java is **not a goal** (draft 4): the JDK is reached only through our own runtime, and a newcomer can write
and understand a useful service without ever thinking in Java classes. (Draft 3 promised bounded Java interop; see ADR 0021.)

**Promise (one sentence):** non-null means non-null, recoverable failures are values, and tasks have structured lifetimes. (Draft 3 added
"and Java libraries remain usable within documented limits"; withdrawn by ADR 0021.) (Panics, reflection and framework magic stay outside the promise of *avoiding* them;
a panic keeps its identity and stack trace, and boundary checks still run.) GC pauses, data races, deadlocks, resource exhaustion and
foreign-code failures still exist; the language does not claim otherwise.

**Independence.** Uira owns its semantics, standard-library API, collections, task and channel runtime, compiler, bytecode, build tool,
formatter, test runner and error messages. It depends on the JVM platform (bytecode rules, JIT, GC, memory model, JDK networking, files
and cryptography). The rule that keeps this honest, **so that no outside bug can block the project while we wait for a fix**:

1. nothing the user sees is tied to a library we do not control: the standard library exposes Uira types and APIs, never `java.util.*`;
   Java sits behind a thin Uira layer (`uira.runtime`), so an implementation can be replaced without changing any Uira program;
2. collections, algorithms and channels are written in Uira over minimal JVM primitives (arrays, virtual threads, IO);
3. the runtime ships pre-compiled and the JDK version is pinned for distribution; a workaround in the emitted bytecode is always possible,
   and a patched OpenJDK is the last resort;
4. the compiler and the bytecode are ours: no `javac`, and no third-party bytecode library (the JDK's own class-file API is used);
5. tests run against more than one JDK (21 and the concurrency baseline);
6. the IR does not depend on JVM details, so a second backend stays possible (it is not planned: native code is Harpia's mission).

A JVM bug (JIT, GC, verifier) can only be worked around or patched, never fixed instantly; that is the cost of the JVM and is written
down, not hidden.

Design budgets, as pressure rather than guarantees: a short language tutorial (about 25 pages; the standard library, concurrency and
interop references are counted apart), at most about 35 keywords, one preferred way to write each common thing.

Success criterion: **a newcomer can write and understand a useful service in Uira without thinking in Java classes, and can still call
Java when needed.**

## 1b. What we take from Kof, and what we do not

Kof (github.com/KofLang/Kof4j) was read on 2026-12-08 (documentation, not code). It has its own frontend, a typed stack-machine IR and
several backends (JVM bytecode through ASM, native assembly, JS, and an IR interpreter). The separation *language, compiler, target* is
the one Uira keeps.

Taken:
- **Human first**: `record User(name String, email String)` is the whole class. Less code must not mean less capability.
- **Compile directly**: source, checker, own typed IR, verifier, bytecode. No Java source and no `javac`.
- **IR independent of the backend**, and a **runtime that is pre-compiled and linked by use** (small modules), not generated as text and
  compiled with `javac` on the user's machine (a problem Kof's own audit lists).
- **`spawn` and channels on virtual threads**, with structured scopes added (Kof joins tasks only at program exit).
- **Tests, formatter, debugger (DAP) and language server** as part of the tool.
- **Errors found at compile time** where statically detectable; the language does not change meaning between tools.

Not taken, on purpose:
- **Many backends at once** (native, JS, Android): one backend until the language is proven.
- **Polling `select`** (Kof polls every millisecond): Uira's `select` must block.
- **Loose subtyping** (Kof accepts any class where another is expected): the IR verifier exists to forbid this.
- **Breadth claims** ("many worlds") as identity; our promises are the ones in section 1, each testable.

## 2. Principle

**Our own language first.** (Draft 3: "Java compatibility without weakening our guarantees"; withdrawn by ADR 0021.) Language design decisions are made for Uira
programmers, not for Java's shapes. When Java's semantics conflict with ours, our guarantees survive and the friction is explicit,
visible in the code at the boundary. Java interop is bounded: a sound, documented subset, with unsupported constructs rejected clearly
rather than guessed.

## 3. Frozen decisions

### Null and the Java boundary (F1) — Java parts SUPERSEDED by ADR 0021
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

### Collections (F2) — SUPERSEDED by the collections proposal (own collections, immutable by default; ADR to come)
- `[T]` / `List[T]`, `Map[K, V]`, `Set[T]` are **read-only views**, not immutable snapshots.
- `MutList`, `MutMap`, `MutSet` are the `java.util` types (`List`, `Map`, `Set` interfaces, with `ArrayList`, `LinkedHashMap`,
  `LinkedHashSet` as the default factories): no conversion on Java calls. `let` fixes the binding only. Whether a
  read-only view may be passed to a Java parameter that mutates it is decided in ADR 0006.
- Builders produce read-only results without claiming deep immutability. Boundary element checks stay necessary.
- Persistent collections are a future library, not the default.

### Interop (F3, revised) — SUPERSEDED by ADR 0021 (not a goal; the code stays frozen until removed)
- Essential: calling Java, exporting APIs Java can call, callbacks, arrays, primitives and strings, and explicit failure adapters.
  Optional: inheriting from arbitrary Java classes, reflection-driven frameworks, full source-level Java parity.
- We guarantee predictable mappings and explicit adapters, not identical ergonomics in both directions.
- Java types do not appear in the standard-library API; Java collections keep explicit interop names. A conversion says whether it
  copies, boxes or aliases.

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

### Types and data (syntax SUPERSEDED by the minimal syntax, ADR 0022 to come)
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

### Concurrency (revised, PROVISIONAL until M4)
- Blocking-style code on virtual threads; **no function colouring** (no `async`/`await`/`suspend`): the same function runs directly or
  under `spawn`. Baseline JDK 25 (stable virtual-thread primitives only, behind an owned runtime).
- **One concurrency keyword: `spawn`.** `scope`, `Task`, `Channel`, deadlines and `join` are standard library.
- Every task belongs to a scope; leaving the scope joins its children; a failure requests cancellation of siblings, waits for them and
  returns the failure (secondary failures are kept); no detached tasks by default. Cancellation is cooperative and cannot kill
  uncooperative Java code.
- `Channel[T]`: capacity zero is a rendezvous; `close` drains the buffer and then receive returns `Closed` (never null); sending after
  close is a defined error. `select` comes after channels, blocks without polling, and commits exactly one arm.
- Channels synchronize publication but do not transfer ownership; no promise of race freedom. Deadlocks are diagnosed (task and channel
  dumps, deadlines, test timeouts), not promised away.

### Build and tooling (revised)
- An own `uira` CLI: `new`, `build`, `run`, `test`, `fmt`. A thin Gradle plugin is an adapter, not the required interface.
- Libraries are exported as JARs with their runtime dependencies declared. Package management starts with a manifest, local packages,
  exact versions and a lockfile; no public registry in v1.
- A formatter that aligns code automatically, error codes with help text, tests with every feature and short decision records (ADRs).

## 4. Non-goals for v1

Macros; user-declared overloads (except what Java inheritance needs); reified generics; a second backend; deep immutability;
race-freedom guarantees; checked-exception effects; automatic exception wrapping; implicit error conversions; an integrated web
framework, ORM or dependency injection; universal framework compatibility; compatibility with arbitrary Java reflection.
Reversed from draft 2: concurrency keywords (one, `spawn`), the package manager (own CLI and modest package system), tuples and
extension functions (scheduled after generics and lambdas, tuples limited and extensions imported and statically resolved).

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
| M0, M1 | done: interop experiment; executable core | see `changelog/` |
| M2 | **Close the boundary** (closed as built, ADR 0021; item 24 dropped) | a sound, documented interop subset: lambdas and callbacks, `Result`/`!T`/`?`/`fail`, construction safety, Java to Uira to Java examples; adversarial corpus passes; unsupported constructs fail clearly; no known accepted nullness hole |
| M3 | **Uira core** (starts with the new syntax and own collections; the Java boundary code is removed) | generic functions and enums, nested `match`, inference, own collection ABI, primitive specialization prototype, `uira` CLI, formatter, tests; collections and a useful application written in Uira with no Java in ordinary imports |
| M4 | **Runtime and standard library** | IO, text, time, JSON, scopes, tasks, channels (`select` last); a real concurrent service; cancellation and channel stress tests; documented performance measurements |
| M5 | **Distribution** | package resolution, published JARs, editor support, reproducible builds; an outside user installs, builds, tests and consumes a library without repository-specific instructions |
| M6 | **v1.0** | compatibility, documentation, security, deployment; independent users run maintained applications; ABI and upgrade policy published |

## 6. Open questions

1. The name: **Uira** is the working name; the owner decides (see `NAMES.md`).
2. Compiler implementation language: Java (prototype); revisit when the compiler is written in Uira (bootstrapping is not a goal yet).
2b. **Open (draft 4):** explicit `Ok(...)` instead of success injection; `!T` as `Result[T, Error]` with an own `Error`; annotations and derives (Komodo) are wanted but not urgent. See ADR 0021.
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
