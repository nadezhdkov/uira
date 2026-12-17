# 2. A tour in one program

**Runs today.** The program below is the test [`prototype/tests/run/orders`](../prototype/tests/run/orders/main.uira): the compiler builds it and the suite
compares its output. The syntax is the minimal syntax of [ADR 0022](decisions/0022-minimal-syntax-grammar.md).

```uira
package orders

record Order(id Int, customer String)

record NotFound(id Int) : Error {
    message() -> String = "no order {id}"
    cause() -> ?Error = none
}

enum Lookup {
    Found(order Order)
    Missing
}

parse(raw String) -> !Int {
    if raw == "1" { return 1 }
    if raw == "2" { return 2 }
    if raw == "9" { return 9 }
    return fail("not a number: {raw}")
}

find(id Int) -> Result[Lookup, NotFound] = when id {
    1 -> Ok(Lookup.Found(Order(1, "Ana")))
    2 -> Ok(Lookup.Missing)
    _ -> Err(NotFound(id))
}

describe(raw String) -> !String {
    id := parse(raw)?
    lookup := find(id)?
    return when lookup {
        Lookup.Found(o) -> Ok("found {o.customer}")
        Lookup.Missing  -> Ok("missing")
    }
}

main() {
    for raw in ["1", "2", "9", "x"] {
        when describe(raw) {
            Ok(text) -> println(text)
            Err(e)   -> println(e.message())
        }
    }
}
```

It prints:

```text
found Ana
missing
no order 9
not a number: x
```

- A function has no keyword: `name(a Int) -> T { ... }`, or `name(a Int) -> T = expression`. Everything is public unless it says `private`.
- `:=` binds once; `var` can change. A newline ends a complete statement; there are no semicolons.
- `{raw}` inside a string interpolates.
- `record NotFound(id Int) : Error { ... }` is a record that implements the interface `Error`, which every program sees. `message()` and
  `cause()` are its two methods; `?Error` is "an `Error` or nothing", and `none` is nothing.
- `!Int` is `Result[Int, Error]`. `fail("text")` builds an `Error` with that message. `Result[Lookup, NotFound]` names a precise error type.
- `?` returns early with the error. It does not convert one error into another: `NotFound` goes up through `describe` because it is an `Error`.
  `Ok(...)` and `Err(...)` build a result; a plain value becomes `Ok(value)` only at the `return` of a `!T` function.
- A `when` must cover every variant of an enum and both cases of a `Result`; `_` covers the rest. `when id { 1 -> ... }` also works on numbers and strings.
- Absence is `?T`: `name := find(1) ?? "Unknown"` falls back, and `when user { some(v) -> ... none -> ... }` reads it. See the fixture
  [`tests/syntax/ok/nullable`](../tests/syntax/ok/nullable/main.uira).

## Not working yet

A service needs more than this: an HTTP server, a database, JSON, tasks and channels. None of that exists; the designs are in the
[proposals](proposals/README.md) and the milestones M3 (own collections, generics) and M4 (runtime and standard library) of the [roadmap](roadmap.md).
Lambdas and function types are not in the language yet (a lambda is U0901).
