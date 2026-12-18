# Testing

```sh
make roundtrip   # builds the prototype compiler and the runtime, runs every test of the compiler
make syntax      # roundtrip, then the syntax fixtures of ADR 0022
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

## Continuous integration

There is no workflow today: the one that ran `make fixtures` was removed with the fixtures. The gate before a pull request is the local run of `make roundtrip` and `make syntax`.
