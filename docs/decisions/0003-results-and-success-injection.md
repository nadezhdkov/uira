# 0003: `Result` and success injection

Status: proposed (success injection is PROVISIONAL until M1).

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
