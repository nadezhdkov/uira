# Uira

A statically typed language for the JVM, for backend services. This repository holds the design (`CHARTER.md`, `docs/`,
`docs/decisions/`) and a prototype compiler written in Java 25 (`prototype/`, `runtime/`, tests in `prototype/tests/` and
`tests/`). Java interop is not a goal (ADR 0021).

## Rules

- Never work on `main`. Each task gets a branch `<type>/<slug>` (`feat`, `fix`, `docs`, `test`, `refactor`, `chore`),
  a worktree `../uira-<slug>` and a pull request. Do not merge a pull request: the owner does.
- Conventional Commits. A decision that changes the charter or an ADR is written in the same pull request.
- Language: everything in the repository (docs, code, comments, commits, pull requests) is in English. Talk to the
  owner in Portuguese.
- A feature ships with tests: a program that works, and one test per error. The program that works is a
  Uira program that is compiled, run and compared with its expected output. Every error has a code and, when possible, a `help` line.
- No new dependencies and no new tools without asking. The compiler's implementation language is decided by M0, not before.
- Honest status: documents say what is decided, proposed, or not done. No performance claims without benchmarks.
- `rounds/` is the record of the Claude and Codex discussion: never edit it after the fact.
- JDK: Java 21 is at `/usr/lib/jvm/java-21-openjdk` (the default `java` here is 17).
