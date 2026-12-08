# Roadmap

Milestones are in [CHARTER.md](../CHARTER.md), section 5. Status:

| | Content | Status |
| --- | ------- | ------ |
| M0 | The first milestone: an interop experiment, then the compiler's language | done (Java 25, [ADR 0010](decisions/0010-compiler-language.md)) |
| M1 | Executable core | not started |
| M2 | Boundary guarantees | not started |
| M3 | Backend integration | not started |
| M4 | v1 readiness | not started |

## M0 tasks

| # | Task | Status |
| - | ---- | ------ |
| 1 | Freeze the provisional ABI | done ([ADR 0002](decisions/0002-jvm-target-and-abi.md)) |
| 2 | Adversarial Java fixtures | done ([fixtures](../fixtures/README.md)) |
| 3 | Sketch versioned stubs | done ([ADR 0008](decisions/0008-stubs.md), not frozen) |
| 4 | Compare bytecode tooling with tiny emitters | done ([ADR 0009](decisions/0009-bytecode-emitter.md)) |
| 5 | Minimal round trip: source, typed IR, bytecode, Java; choose the compiler's language | done ([ADR 0010](decisions/0010-compiler-language.md), [`prototype/`](../prototype/README.md)) |

## Conditional work from ADR 0011

Derived JSON codecs (an M3 experiment, in v1 only if it passes its adversarial tests), `uira run file.uira` (after M2), the first five
`uira.std` modules.

## After v1 (not scheduled)

Persistent collections, tuples, extension functions, a Gson-like `decode[T]` built on annotations, channels and mutex
wrappers, a formatter and language server, a package manager. See the non-goals in the charter.
