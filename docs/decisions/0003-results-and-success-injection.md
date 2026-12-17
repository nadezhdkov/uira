# 0003: `Result` and success injection

Status: proposed (success injection is PROVISIONAL until M1). Implemented in the prototype by M2 item 22 (2026-12-09); the choices of that step are in "As implemented" below, and the owner has not confirmed them.
**Amended by [ADR 0023](0023-errors-as-values.md)** (accepted 2026-12-17): `!T` is `Result[T, Error]`, success injection is narrow (only at `return`), `try[E]` is gone. "As implemented" below records each step.

## Decision
- `Result[T, E]` is a library sealed type with `Ok(value)` and `Err(error)`. `!T` is `Result[T, Throwable]`.
- `?` propagates when the error type is a subtype of the function's error type. No implicit error conversions.
- Where a `Result[T, E]` is expected (return, tail, argument), a `T` is accepted and wrapped once. Ordinary
  assignability is tried first; nothing is wrapped twice; when the success value is itself a `Result`, the program
  writes `Result.Ok(...)`. `fail(e)` builds the error.
- There is no `try[E]`: it only turned a Java exception into a `Result`, and Java interop is no longer a goal (ADR 0021). An error leaves a function with `fail` and passes up with `?`.

## TODO
Representation seen from Java: the ordinary sealed ABI comes first (a thrown-on-Err adapter is extra scope, later); `fail` typing
when the success type is inferred.

## As implemented (M2 item 22)

- **Types.** `Result[T, E]` and `!T` (`Result[T, Error]`, [ADR 0023](0023-errors-as-values.md), 2026-12-17) are types of the compiler, the class `uira.rt.Result`. `E` must be an `Error` (U0302); `T` is never `?T`
  (a `Result` holds a value). `Result[Unit, E]` is the result of a function with nothing to return.
- **Success injection** (narrowed by [ADR 0023](0023-errors-as-values.md), 2026-12-16: now only at `return`; in a `let` with a declared type, an argument or a field the program writes `Ok(...)`). It was at `return`, a `let` with a declared type, and arguments: a `T` where a `Result[T, E]` is expected becomes `Result.ok(value)`; a bare `return` does it for `Unit`.
  A `Result` is never wrapped twice: a value that already is a `Result` is not injected, and where the success type is itself a `Result` an injection is U0202 (it needs `Result.Ok(...)`, not supported yet).
- **`fail(x)`** only as `return fail(x)` in a function that returns a `Result` (U0308 elsewhere: its type comes from the return type). A `String` builds a
  `uira.rt.Failure` (an `Error`, no stack trace: ADR 0023) when the error type is `Error`; an error must be an instance of the error type.
- **`e?`** needs a function that returns a `Result` and an error type that is a subtype of the function's (U0303, no conversion). On an `Err` the function returns the same object, after checking that its error is an instance of the function's error class (a `BoundaryViolation` otherwise: Java can build any `Err`).
- **No `try[E]`.** Removed on 2026-12-16 (owner decision). `try` is an unknown name now (U0201, test `result_try_removed`). A `Result` that is dropped in a statement is U0306; the old rule that a bare `try[E] expr` statement propagated is gone with it.
- **`match`** on a `Result`: `Result.Ok(x)` (or `Result.Ok` for a `Unit`), `Result.Err(e)`, `_`; both must be covered (U0212). The `Ok` payload is read as `Object`, checked non-null
  (a Java caller may have built `Ok(null)`) and typed `T`.
- **Not done.** A `main` that returns a `Result`; the generic `Signature` attribute for a `Result` in a method signature (Java sees the raw class); `Result.Ok(...)` and `Result.Err(...)` as
  expressions; `fail` outside `return`; `?` in a lambda for a Java interface. All are reported, never accepted silently.
