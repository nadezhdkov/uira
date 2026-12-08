# M0 fixtures

Task 2 of M0. `make fixtures` compiles everything with `javac --release 21` and runs both directions. There is no Uira
compiler yet, so the Uira side is written **by hand, following ADR 0002**: if Java 21 accepts it and the checks pass,
the ABI is at least consistent; when the compiler exists, its output replaces `abi-ref/` and the same checks must pass.

| Folder | What it is |
|---|---|
| `java-lib/fx` | A hostile Java library: nulls everywhere, callbacks, wildcards, exceptions, constructors. |
| `abi-ref/uira/rt` | The runtime jar of ADR 0002: `Result`, `Panic`, `Boundary`, `Unit`, marker annotations. |
| `abi-ref/shop` | What the compiler must emit for `uira/orders.uira.txt`: a record, a sealed enum, a file class. |
| `uira/` | The Uira source that `abi-ref/shop` stands for (not compiled yet). |
| `java-callers` | `CallUira` (Java -> Uira) and `Hazards` (Uira -> Java: what generated code must do per call). |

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
| `Exceptions.checked()` inside `try[IOException]` | `Err` holds the same object, with its stack trace; a subclass (`AppException`) is caught, its cause kept |
| `Exceptions.unchecked()`, `error()` | not an `IOException`: they propagate unchanged |
| `Constructors` subclass | **HAZARD**: javac sets subclass fields after `super()`, so an override sees null. Uira must store fields before calling `super(...)` (legal in bytecode), so `Hazards` must report `"set"` once the compiler exists |
| `Constructors.Bean` | a class meant for frameworks has nullable fields or a constructor that sets them |

## What building this showed about ADR 0002

- A sealed abstract class with nested `final` variants, a `private` super constructor and `Result.Ok/Err` compile and
  switch exhaustively in Java 21, with no `default`.
- Retyping `Err` by an unchecked cast works at run time, as the ADR says; it needs the `Err` to carry no `T`.
- A `switch` on a null `Lookup` throws `NullPointerException`, which the ADR now documents as Java's own behaviour.
- A `final String` initialised with a literal is a compile-time constant that javac inlines: the constructor hazard only
  shows with a non-constant initialiser. The Uira compiler must treat that case too (a constant never reads null).
