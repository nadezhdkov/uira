# 0023: Errors are values of an own `Error` type; `Result`, `Ok` and `Err` are library

Status: **accepted** (owner, 2026-12-17). Confirmed by the owner on 2026-12-16: `!T` stays, `try[E]` is removed (done, ADR 0003), the error type is an own `Error`, not `Throwable`, success
injection is narrow and `?` does not convert errors. This ADR amends [ADR 0003](0003-results-and-success-injection.md) and the exceptions part of
[ADR 0001](0001-boundary-guarantees.md). The syntax of the examples is the grammar of [ADR 0022](0022-minimal-syntax-grammar.md). Sections 1 to 4, 6 and 7 are implemented (see "As implemented").

## Context

ADR 0003 made `!T` mean `Result[T, Throwable]` because Java code throws `Throwable`s and `try[E]` turned them into errors. ADR 0021 drops Java
interop, and `try[E]` is already gone. `Throwable` is now a Java inheritance that Uira does not need: it drags a stack trace on every error, a
checked/unchecked split, `getMessage()` and `initCause`, and it makes `fail("text")` build a `RuntimeException`. The owner wants Uira, an
independent language, to have its own `Error`.

## Decision

1. **`Error` is a Uira type.** An interface with `message() -> String` and `cause() -> ?Error`. A program defines its own errors by implementing it
   (a record or a class). It is not a `Throwable`: building one does not fill a stack trace, because an error is an expected result, not a crash.
2. **`!T` is `Result[T, Error]`.** `Result[T, E]` requires `E` to be an `Error` (U0302 says "not an `Error`" instead of "not a throwable class").
   A function that needs a precise error type writes `Result[T, NotFound]`.
3. **`Result`, `Ok` and `Err` are library.** `Result[T, E]` is a sealed type of `uira-runtime` with the cases `Ok(value)` and `Err(error)`, usable in
   `when`/`match` like any enum with data. The compiler knows only `!T` and postfix `?`:
   - `e?` returns the error early when the function returns a `Result` whose error type admits the operand's error. **No implicit conversion** (as in ADR 0003);
   - `fail(x)` is sugar for `return Err(x)`; `fail("text")` builds a `Failure`, the library's plain `Error` with a message, when the error type admits it.
4. **Errors and panics are different.** A panic is a bug (a broken non-null contract, overflow, an index out of range, `expect`): it ends the program,
   keeps its stack trace and cannot be caught as a `Result`. An `Error` is a failure the caller is expected to handle.
5. **Illustrative example** (grammar pending):
   ```
   record NotFound(id Long) : Error { message() = "no order {id}"  cause() = null }

   find(id Long) -> !Order {
       row := db.query(id)?
       return row.toOrder() ?? fail(NotFound(id))
   }
   ```
6. **Success injection is narrow (owner, 2026-12-16).** A plain `T` is accepted only at the `return` (or the tail) of a `!T` function and becomes `Ok(x)`.
   Everywhere else (fields, arguments, `??`, a `Result` inside a `Result`) the program writes `Ok(x)`. Nothing is wrapped twice.
7. **`?` does not convert errors (owner, 2026-12-16).** It propagates only when the error type is a subtype of the function's; otherwise the program
   uses `when` and builds the error itself. A conversion rule can be added later without breaking programs.

## As implemented

Parser PR 3 (2026-12-16) did the language surface of sections 3, 6 and 7: `Ok`/`Err` in the prelude, narrow success injection, no conversion at `?` (it never had one). **Own `Error`, PR 1 (2026-12-17)**, sections 1, 2 and 4 are done in the prototype:
- `Error` is an interface of the compiler's prelude (`message() -> String`, `cause() -> ?Error`), declared from a built-in source and never emitted; the runtime jar holds the hand-written `uira.rt.Error` it links to.
  A program sees `Error` without an import, and a class of its own named `Error` shadows it. A class implements it with the normal interface rules (U0232 when `message` or `cause` is missing).
- `!T` is `Result[T, Error]`; `Result[T, E]` needs `E` to be an `Error` (U0302, "must be an `Error`"); `uira.rt.Result` is `Result<T, E extends Error>`.
- `fail("text")` builds `uira.rt.Failure`, an `Error` with a message, no cause and no stack trace, and only when the error type is `Error` itself (U0308 otherwise). `fail(x)` and `?` keep their subtype rule (U0308, U0303).
- `IOException`, `Throwable` and the other JDK exceptions are not errors: they cannot be a `Result`'s error type. The ABI fixtures (`fixtures/abi-ref`, `CallUira`) now carry a `Failure` where they carried the JDK exception.
- **Records that are an `Error` (PR 2, 2026-12-17):** `record NotFound(id Int) : Error { message() -> String = ...  cause() -> ?Error = none }` works, and the fixture `tests/syntax/ok/errors` passes (with `Int` ids: the prototype has no `Long` fields). `expect` and the panic path are untouched.

## Consequences

- **ADR 0003 changes when this is accepted:** `!T` is `Result[T, Error]`; `Failure` stops being a `RuntimeException`; the "As implemented" notes on `Failure`
  and `Throwable` are replaced. ADR 0001's bullet on Java exceptions disappears with the Java boundary.
- **Runtime and compiler (later PR, with the new syntax):** `uira.rt.Error`, `Result<T, E extends Error>`, `Failure implements Error`; the checker's
  U0302, U0303 and U0308 are reworded; the tests that use `IOException` or `Throwable` as an error type are rewritten. Nothing changes in this PR.
- **The ADR 0020 question (panic or store fields before `super`) is moot:** extending Java classes goes away with the boundary.
- Errors are cheaper than exceptions (no stack trace), but there is no benchmark and none is claimed.
- A Java library that throws is not reached any more, so no `Throwable` becomes an `Error` at the boundary. The `uira-runtime` wrappers over the JDK
  turn the exceptions they expect into `Err` themselves, in code we write.
- Risk: without stack traces, an error that is turned into a panic (`expect`) must carry its own message and `cause` chain to be debuggable.

## Plan

1. This PR: the ADR and the changelog. No compiler change.
2. ADR 0022 (grammar), then the parser migration.
3. A PR for `Error`, the new `Result` bound, `fail`, with a test per error code, after the new syntax lands.
