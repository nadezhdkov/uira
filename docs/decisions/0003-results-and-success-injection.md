# 0003: `Result` and success injection

Status: proposed (success injection is PROVISIONAL until M1). Implemented in the prototype by M2 item 22 (2026-12-09); the choices of that step are in "As implemented" below, and the owner has not confirmed them.

## Decision
- `Result[T, E]` is a library sealed type with `Ok(value)` and `Err(error)`. `!T` is `Result[T, Throwable]`.
- `?` propagates when the error type is a subtype of the function's error type. No implicit error conversions.
- Where a `Result[T, E]` is expected (return, tail, argument), a `T` is accepted and wrapped once. Ordinary
  assignability is tried first; nothing is wrapped twice; when the success value is itself a `Result`, the program
  writes `Result.Ok(...)`. `fail(e)` builds the error.
- `try[E] expr` is a prefix expression; `(try[E] expr)?` catches and propagates.

## TODO
Representation seen from Java: the ordinary sealed ABI comes first (a thrown-on-Err adapter is extra scope, later); `fail` typing
when the success type is inferred.

## As implemented (M2 item 22)

- **Types.** `Result[T, E]` and `!T` (`Result[T, Throwable]`) are types of the compiler, the class `uira.rt.Result`. `E` must be a throwable class (U0302); `T` is never `?T`
  (a `Result` holds a value). `Result[Unit, E]` is the result of a function with nothing to return.
- **Success injection** at `return`, a `let` with a declared type, and arguments: a `T` where a `Result[T, E]` is expected becomes `Result.ok(value)`; a bare `return` does it for `Unit`.
  A `Result` is never wrapped twice: a value that already is a `Result` is not injected, and where the success type is itself a `Result` an injection is U0202 (it needs `Result.Ok(...)`, not supported yet).
- **`fail(x)`** only as `return fail(x)` in a function that returns a `Result` (U0308 elsewhere: its type comes from the return type). A `String` builds a
  `uira.rt.Failure` (a `RuntimeException`) when the error type admits it (`!T`, `Throwable`, `Exception`, `RuntimeException`); a throwable must be an instance of the error type.
- **`e?`** needs a function that returns a `Result` and an error type that is a subtype of the function's (U0303, no conversion). On an `Err` the function returns the same object, after checking that its error is an instance of the function's error class (a `BoundaryViolation` otherwise: Java can build any `Err`).
- **`try[E] body`** catches `E` and its subclasses and gives `Result[T, E]` holding that same exception object; anything else passes through (an uncaught exception ends the
  program as a panic). It is emitted only where the operand stack is empty: a whole statement, the value of a `let` or `return`, or the operand of `?` there (U0309 elsewhere).
  **A statement that is a bare `try[E] expr` propagates the error** (it is `(try[E] expr)?` with the value dropped), which is what the corpus case `try_checked` writes; the ADR
  text above only had the parenthesised form. A `Result` that is dropped in any other statement is U0306.
- **`match`** on a `Result`: `Result.Ok(x)` (or `Result.Ok` for a `Unit`), `Result.Err(e)`, `_`; both must be covered (U0212). The `Ok` payload is read as `Object`, checked non-null
  (a Java caller may have built `Ok(null)`) and typed `T`.
- **Not done.** A `main` that returns a `Result`; the generic `Signature` attribute for a `Result` in a method signature (Java sees the raw class); `Result.Ok(...)` and `Result.Err(...)` as
  expressions; `fail` outside `return`; `try[E]` inside an expression; `?` in a lambda for a Java interface. All are reported, never accepted silently.
