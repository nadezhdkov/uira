# Testing

```sh
make roundtrip   # builds the prototype compiler and the runtime, runs every test of the compiler
make syntax      # roundtrip, then the syntax fixtures of ADR 0022
make fixtures    # the hand-written ABI of M0 (frozen)
```

## The compiler: `make roundtrip`

Needs JDK 21, JDK 25 and make. It compiles the compiler and `runtime/`, then runs ([prototype/README.md](../../prototype/README.md) lists them):

- `IrVerifierTest`: invalid IRs built by hand that the verifier must reject.
- `RunTest`: every program that must run is compiled, run, and its output compared with `expected.out`.
- `CompilerTest`: every program of `prototype/tests/bad/` must give exactly one error with a given code and line. Every error has a code
  ([error-codes.md](../language/error-codes.md)) and a test. The typed IR of one program is compared with a golden file. The parser and the checker are cut at every
  character of the syntax programs and must never crash or hang.
- Callers written in Java 21 that call the emitted classes with `-Xverify:all`: records, enums, classes, results, several files.

A bug gets a regression test. Expected-output files are regenerated only after an intended change (`UIRA_BLESS=1 make roundtrip`), and the diff is read.

## The syntax fixtures: `make syntax`

`tests/syntax/` holds programs written before the parser change: `ok/<case>` must compile and print `expected.out`, `bad/<case>` must give exactly the errors in `expect`.
`passing.txt` and `passing-bad.txt` list the cases the parser passes; a case is added to them in the pull request that makes it pass
([tests/syntax/README.md](../../tests/syntax/README.md)). `tests/m1/` is the M1 acceptance corpus, run the same way.

## The hand-written ABI: `make fixtures`

```sh
make fixtures
```

Compiles `fixtures/java-lib` (a hostile Java library), `fixtures/abi-ref` (the ABI of ADR 0002 written by hand) and
`fixtures/java-callers` with `javac --release 21`, runs three programs and builds two jars to read the markers through reflection from jars only:

- `CallUira`: Java calling the emitted ABI (records, sealed enums, `Result`, boundary checks).
- `Hazards`: what generated code must do for each call into the hostile library.
- `JarConsumer`: nullness and `Rune` markers, generic signatures and records read from the jars, with no sources.

`Check.that` and `Check.throwsA` are **acceptance checks** (what Uira must do). `Check.control` shows that Java really is hostile in that way, so a
nearby acceptance check is not vacuous; it never counts as proof about Uira. These fixtures are frozen: Java interop is not a goal
([ADR 0021](../decisions/0021-leave-java-interop.md)), and the compiler no longer reads Java: they stay as the record of the ABI of ADR 0002 until a pull request removes them.

## Continuous integration

`.github/workflows/fixtures.yml` runs `make fixtures` on JDK 21. It is red while the GitHub free quota is exhausted; the gate before a pull request is the local run of the three commands above.
