# M1 acceptance corpus

Programs that the M1 compiler must run, and programs it must reject, written before the compiler. See
[the matrix](../../docs/language/m1-matrix.md) for what each feature is and which decisions the corpus assumes.

| Folder | Contents |
|---|---|
| `ok/<case>/` | `*.uira` (the entry is the file with `fn main`), `expected.out`; optional `expected.exit` and `expected.stderr` (a fragment that stderr must contain) |
| `bad/<case>/` | `*.uira` and `expect`: one `CODE file:line` per line; the compiler must report exactly these errors, nothing more |

`passing.txt` lists the cases the compiler already passes; `make roundtrip` compiles and runs exactly those (a case not listed is pending, not failing). `make corpus` checks that the corpus is well formed (every case has its expectation files, every expected error code is defined in
[error-codes.md](../../docs/language/error-codes.md)). It does not compile anything. The runner that does arrives with PR 11 of the plan.

The `classes` and `control_flow` cases use syntax that is only proposed (see the matrix); they will change with PRs 6 and 9, and that
is expected. The cases are a specification, not a proof: until the compiler passes them, none of the features they show is implemented.
