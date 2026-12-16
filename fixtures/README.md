# M0 fixtures

Task 2 of M0. `make fixtures` compiles everything with `javac --release 21` and runs both directions. There is no Uira
compiler yet, so the Uira side is written **by hand, following ADR 0002**: if Java 21 accepts it and the checks pass,
the ABI is at least consistent; when the compiler exists, its output replaces `abi-ref/` and the same checks must pass.

| Folder | What it is |
|---|---|
| `java-lib/fx` | A hostile Java library: nulls everywhere, callbacks, wildcards, exceptions, constructors. |
| (runtime) | The runtime jar of ADR 0002 now lives in [`runtime/`](../runtime/README.md): `Result`, `Panic`, `Boundary`, `Unit`, marker annotations. The fixtures compile against it. |
| `abi-ref/shop` | What the compiler must emit for `uira/orders.uira.txt`: a record, a sealed enum, a file class. |
| `uira/` | The Uira source that `abi-ref/shop` stands for (not compiled yet). |
| `stubs` | The stub format of ADR 0008: a prototype reader (`StubReader`), the stub of the fixture library (`fx.stub`), and the cases that must be rejected (`bad/`). `StubTest` runs them. |
| `java-callers` | `CallUira` (Java -> Uira), `Hazards` (Uira -> Java: what generated code must do per call) and `JarConsumer` (reads the markers from jars only, through reflection). |

## Controls and acceptance checks

`Check.that` and `Check.throwsA` are **acceptance checks**: what the Uira side must do. `Check.control` shows that Java really
does the hostile thing, so an acceptance check beside it is not vacuous; a failed control means the fixture is broken, not
the compiler. Controls do not count as proof of anything about Uira.

## Contracts: what Uira must make of each Java member

| Member | Uira type or behaviour |
|---|---|
| `NullReturns.unannotated()` | `?String` |
| `NullReturns.declaredNullable()` | `?String` |
| `NullReturns.honest()` | `String`, with a boundary check on the return |
| `NullReturns.lying()` | `String`; the check panics with `BoundaryViolation` naming `fx.NullReturns.lying` |
| `listWithNull()`, `arrayWithNull()`, `mapWithNullValue()` | the container is `List[String]` etc.; reading a null element panics |
| `NullReturns.SHARED` | a live view: a null added by Java later panics when read |
| `NullReturns.field` | `?String` (a public mutable field) |
| `orDefault(@Nullable String)` | accepts `?String` |
| `length(String)` | accepts `String` only; passing `?String` is a compile error |
| `Callbacks.Handler.handle(String)` as written in Uira | the parameter is checked on entry: Java passing null panics, never reaches the body |
| `Wildcards.numbers()` | `List[out Number]`; `fill(List<? super Integer>)` takes `List[in Int]` |
| `Wildcards.anything()` | `List[out Any?]` |
| `Wildcards.raw()` | read as `List[Any?]` or refused with an error code; not silently typed |
| `Wildcards.max` | the recursive bound is accepted |
| `Exceptions.checked()` | Java throws the same object, with its stack trace; a subclass (`AppException`) keeps its cause (control for Java behaviour: Uira has no `try[E]` since 2026-12-16) |
| `Exceptions.unchecked()`, `error()` | not an `IOException`: they propagate unchanged, as a panic in Uira |
| `Constructors` subclass | **HAZARD**: javac sets subclass fields after `super()`, so an override sees null. Uira does not move the stores (they need not be constants); it checks the read: a non-null field read before its constructor set it is a `BoundaryViolation` (ADR 0020, corpus case `constructor_escape`). `Hazards` holds the control (observes `null`) |
| `Hostile.Box<T>.get()`, `Hostile.Source<T>` default, `Hostile.Names` covariant override | checked after generic substitution, through both receivers |
| `Hostile.nullOptional()` | a violation, never an empty `Optional` |
| `Hostile.varargsLength` | a null array and an array holding null are different; `?String` elements only |
| `Hostile.boxedWithNull()` | checked before unboxing |
| `Hostile.loneSurrogate()` | `Char` keeps it; a `Rune` check refuses it (surrogates, past U+10FFFF, null boxed) |
| `Hostile.Persisted` | deserialization skips constructors: a field read through checked access, or the type excluded from the guarantee |
| reflection on `final` fields | outside the guarantee for ordinary classes (records forbid it); reads are still checked |
| `Constructors.Bean` | a class meant for frameworks has nullable fields or a constructor that sets them |

## Not covered yet (needs the compiler, or is nondeterministic)

Automatic checks and imported types, diagnostics for refused Java members (raw types), static-initialiser reentrancy,
`this` escape from inner classes, and finalizer resurrection (GC-triggered, so no deterministic test).

## What building this showed about ADR 0002

- A sealed abstract class with nested `final` variants, a `private` super constructor and `Result.Ok/Err` compile and
  switch exhaustively in Java 21, with no `default`.
- Type-use markers (`@NonNull`, `@Rune`) on parameters, returns and generic arguments survive in a jar and are readable
  through `AnnotatedType` without any of our code (`JarConsumer`).
- Retyping `Err` by an unchecked cast works at run time, as the ADR says, and `describeFrom(r) == r` proves no copy is made; it needs the `Err` to carry no `T`.
- A `switch` on a null `Lookup` throws `NullPointerException`, which the ADR now documents as Java's own behaviour.
- A `final String` initialised with a literal is a compile-time constant that javac inlines: the constructor hazard only
  shows with a non-constant initialiser. The Uira compiler must treat that case too (a constant never reads null).
