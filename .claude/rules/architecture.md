# Architecture

Planned pipeline (`docs/architecture/overview.md`): lexer, parser, checker, typed IR, bytecode emitter, plus the readers
of Java class files and stubs. The implementation language of the compiler is chosen by M0, not before.

- The charter and the ADRs in `docs/decisions/` are the contract. A change to a decision is its own pull request, with the
  ADR edited and the reason written.
- A feature the compiler does not support yet is an error with a code that names the milestone, never a crash.
- Every error has a code (`docs/language/error-codes.md`), a span and, when possible, a `help`.
- The emitted bytecode follows ADR 0002. A deviation is found by a fixture first and then written into the ADR.
- The runtime jar (`uira-runtime`) has no dependencies. Do not add dependencies or tools without asking.
- No performance claims without benchmarks.
