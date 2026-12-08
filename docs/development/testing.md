# Testing

```sh
make fixtures
```

Compiles `fixtures/java-lib` (a hostile Java library), `fixtures/abi-ref` (the ABI of ADR 0002 written by hand) and
`fixtures/java-callers` with `javac --release 21`, runs the three programs, and builds two jars to read the markers through
reflection from jars only:

- `CallUira`: Java calling the emitted ABI (records, sealed enums, `Result`, boundary checks, identity of exceptions).
- `Hazards`: what generated code must do for each call into the hostile library.
- `JarConsumer`: nullness and `Rune` markers, generic signatures and records read from the jars, with no sources.
- `make corpus` checks the shape of the M1 acceptance corpus in `tests/m1` (programs that must run, and programs that must be rejected with exact codes and lines); the compiler runs it from PR 11 of the M1 plan.
- `StubTest`: the stub format of [ADR 0008](../decisions/0008-stubs.md): every nullness contract of the fixtures is written
  as a stub and checked against the real classes; conflicts and mismatches must produce U0401, U0402 and U0403.

`Check.that` and `Check.throwsA` are **acceptance checks** (what Uira must do). `Check.control` shows that Java really is
hostile in that way, so a nearby acceptance check is not vacuous; it never counts as proof about Uira.

## When the compiler exists

Every feature gets a program that works, a test per error code and an interop test against a fixture. The output of the
compiler replaces `fixtures/abi-ref`, and `CallUira`, `Hazards` and `JarConsumer` must pass unchanged. The parser and checker
are cut at every character of every test program and must never crash or hang. Expected-output files are regenerated
only after an intended change, and the diff is read.

CI (`.github/workflows/fixtures.yml`) runs `make fixtures` on JDK 21.
