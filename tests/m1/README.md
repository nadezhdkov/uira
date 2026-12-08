# M1 acceptance corpus

Programs that the M1 compiler must run, and programs it must reject, written before the compiler. See
[the matrix](../../docs/language/m1-matrix.md) for what each feature is and which decisions the corpus assumes.

| Folder | Contents |
|---|---|
| `ok/<case>/` | `*.uira` (the entry is the file with `fn main`), `expected.out`; optional `expected.exit` and `expected.stderr` (a fragment that stderr must contain) |
| `bad/<case>/` | `*.uira` and `expect`: one `CODE file:line` per line; the compiler must report exactly these errors, nothing more |

`passing.txt` and `passing-bad.txt` list the cases the compiler already passes; `make roundtrip` compiles and runs exactly those (a case not listed is pending, not failing): positive cases are run on JDK 21 with `-Xverify:all` and compared with `expected.out` (and `expected.exit`, `expected.stderr`); negative cases must give exactly the errors in `expect`, and write no class file. `make corpus` checks that the corpus is well formed (every case has its expectation files, every expected error code is defined in
[error-codes.md](../../docs/language/error-codes.md)). `make m1` is the gate: it runs everything and fails while any case is pending.

The `classes` and `control_flow` cases use syntax that is provisional (see the matrix and the changelogs 0.0.10 and 0.0.13): the owner has not confirmed it.

## Status of the gate

Positive: 6 of 14 pass (`hello`, `strings`, `panic_div_zero`, `panic_overflow`, `control_flow`, `classes`). Negative: 18 of 18 pass.

The 8 pending positive cases need language outside the eleven PRs of the M1 plan:

| Case | What it still needs |
|---|---|
| `arithmetic` | `Long` and `1L` literals, widening `Int` to `Long` (ADR 0005) |
| `enums_match` | arrays `[a, b]` and `for x in xs`, `if` as an expression, nested patterns |
| `records` | arrays, generic `MutMap[K, V]`, `??` |
| `multifile` | arrays and the type `[T]`, `for x in xs` |
| `interop_java` | generics (`MutList[String]`), Java static calls such as `Collections.sort`, `Integer.parseInt` |
| `optionals` | `??`, `some(w)` / `none` patterns, `.expect(...)` on `?T` |
| `panic_expect` | `.expect(...)` on `?T` |
| `panic_index` | arrays and `xs.get(i)` with a bounds panic |

Common to most: arrays and generics (`[T]`, `MutList`, `MutMap`), `??` and `.expect`, `if` as an expression, `Long`. They are the next work for M1
(or the corpus is changed by the owner); "M1 passed" cannot be claimed before they pass.
