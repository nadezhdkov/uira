**BLOCKING**

- **Missing option values crash with exit 1 instead of usage exit 2.** [Main.java:38](/home/hope/Documents/projects/uira-m1gate/prototype/src/uirac/Main.java:38) unconditionally increments the argument index for `--jdk`, `--rt`, `--cp`, `--stub`, and `-d`. Reproduced with `check --jdk <jdk> --cp`: uncaught `IndexOutOfBoundsException`. Validate values before consuming them.
- **Unknown options and extra source arguments silently overwrite the source.** [Main.java:45](/home/hope/Documents/projects/uira-m1gate/prototype/src/uirac/Main.java:45). Reproduced: `check … tests/m1/bad/type_mismatch tests/m1/ok/hello` exits **0**, ignoring the invalid program. `check … --bogus tests/m1/ok/hello` also succeeds. Reject unknown options and multiple sources.
- **`--` silently discards arguments for build/check.** [Main.java:44](/home/hope/Documents/projects/uira-m1gate/prototype/src/uirac/Main.java:44). Reproduced: `check … tests/m1/ok/hello -- ignored` succeeds. Only `run` consumes `programArgs`; other commands should reject this syntax or implement an explicit end-of-options convention.

**NON-BLOCKING**

- **Negative tests leak temporary directories.** [RunTest.java:54](/home/hope/Documents/projects/uira-m1gate/prototype/tests/java/RunTest.java:54) creates one per case without deletion—18 per invocation. Use outer `finally` cleanup. The positive runner already has the same issue.
- **The runner does not test diagnostic ordering.** [RunTest.java:63](/home/hope/Documents/projects/uira-m1gate/prototype/tests/java/RunTest.java:63) sorts actual diagnostics before comparison, so the changelog’s “deterministic diagnostics … now tested” claim is too strong. It checks diagnostic membership and multiplicity.
- **`make m1` does not run “everything above.”** [Makefile:44](/home/hope/Documents/projects/uira-m1gate/Makefile:44) depends only on `roundtrip`, excluding `fixtures`, `bytecode`, and `corpus`. Adjust dependencies or narrow the documentation.
- **The missing-runtime CLI test depends on the environment.** [Makefile:86](/home/hope/Documents/projects/uira-m1gate/Makefile:86) expects exit 2 without `--rt`, but a valid `UIRA_RT` makes that invocation succeed. Unset the variable for this test.

Other inspected behavior looks sound: runtime classpath includes output, runtime, and every `--cp`, using the platform separator; the target JDK launches the program and its exit status is returned. `runProgram` cleans up through `finally` on normal returns and exceptions. Both file and folder inputs are supported; I verified `check` on both.

I found no concrete over-suppression: `failedImports` is per file, valid function lookup takes precedence, and arguments are still checked. `superError` suppresses the derivative missing-superclass error while retaining argument checks and errors for `super(...)` on interface-only inheritance. The `pub` branch still requires a valid declaration; malformed `pub open …` does not become accepted. `!T` produces U0901 as intended.

**The M1 status claim matches the repository, with a verification limit.** There are 14 positive cases, six listed as passing, and eight pending. Using the existing compiled compiler, all eight pending cases failed `check`, all six listed positives passed `check`, and **18/18 negatives returned 1 with exactly the expected code/file/line diagnostics**.

I did not rebuild, execute positive programs, or run `make m1`, because those write files. Thus this confirms the counts and negative diagnostics, not a fresh full runtime gate run. No files were written.