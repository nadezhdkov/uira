# Testing

- Today `make fixtures` is the test suite: it compiles the Java fixtures and the hand-written ABI with `javac --release 21`
  and runs `CallUira`, `Hazards` and `JarConsumer`. It must pass before a pull request is opened.
- Every feature needs: a program that works, one test per error (each error has a code). The program is a Uira program
  under `prototype/tests/run/` that `RunTest` compiles, runs and compares with its expected output. Java interop is not
  a goal (ADR 0021), so no test needs a Java fixture; the fixtures that remain are being removed.
- The local gate is `make roundtrip`, `make syntax` and `make fixtures`; CI is red for billing.
- A **control** (`Check.control`) shows that Java does the hostile thing; an **acceptance check** (`Check.that`,
  `Check.throwsA`) says what Uira must do. Never count a control as proof about Uira.
- A bug gets a regression test. Expected-output files are regenerated only after an intended change, and the diff is read.
- The compiler must never crash or hang on bad input: when there is a parser, a test cuts every test program at every
  character.
