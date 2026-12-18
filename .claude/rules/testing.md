# Testing

- Every feature needs: a program that works, one test per error (each error has a code). The program is a Uira program
  under `prototype/tests/run/` that `RunTest` compiles, runs and compares with its expected output. Java interop is not
  a goal (ADR 0021), so no test needs a Java fixture.
- The local gate is `make roundtrip` and `make syntax`; CI is red for billing.
- A bug gets a regression test. Expected-output files are regenerated only after an intended change, and the diff is read.
- The compiler must never crash or hang on bad input: when there is a parser, a test cuts every test program at every
  character.
