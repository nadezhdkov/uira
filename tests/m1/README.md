# M1 acceptance corpus

Programs that the M1 compiler must run, and programs it must reject, written before the compiler. See
[the matrix](../../docs/language/m1-matrix.md) for what each feature is and which decisions the corpus assumes.

| Folder | Contents |
|---|---|
| `ok/<case>/` | `*.uira` (the entry is the file with `fn main`), `expected.out`; optional `expected.exit` and `expected.stderr` (a fragment that stderr must contain) |
| `bad/<case>/` | `*.uira` and `expect`: one `CODE file:line` per line; the compiler must report exactly these errors, nothing more |

`passing.txt` and `passing-bad.txt` list the cases the compiler already passes; `make roundtrip` compiles and runs exactly those (a case not listed is pending, not failing): positive cases are run on JDK 21 with `-Xverify:all` and compared with `expected.out` (and `expected.exit`, `expected.stderr`); negative cases must give exactly the errors in `expect`, and write no class file. `make corpus` checks that the corpus is well formed (every case has its expectation files, every expected error code is defined in
[error-codes.md](../../docs/language/error-codes.md)). `make m1` is the gate: it runs everything and fails while any case is pending.

The `classes`, `control_flow`, `optionals`, `records` and `interop_java` cases use syntax that is provisional (see the matrix and the changelogs 0.0.10 and 0.0.13): the owner has not confirmed it.

## Status of the gate

**The gate passes** (`make m1`): all 14 positive cases run and give the expected output, exit code and error text, and all 18 negative cases give exactly the expected errors.
Reaching it took PRs 1 to 15 of the [roadmap](../../docs/roadmap.md); that the milestone is done is for the owner to say, because the corpus and the
matrix mark several syntax choices as provisional (`init(...)` and `Dog()`, `override`, bean accessors, `xs.get(i)` instead of `xs[i]`, `MutList[T]()`).
