# Roadmap

Milestones are in [CHARTER.md](../CHARTER.md), section 5. Status:

| | Content | Status |
| --- | ------- | ------ |
| M0 | The first milestone: an interop experiment, then the compiler's language | in progress |
| M1 | Executable core | not started |
| M2 | Boundary guarantees | not started |
| M3 | Backend integration | not started |
| M4 | v1 readiness | not started |

## M0 tasks

| # | Task | Status |
| - | ---- | ------ |
| 1 | Freeze the provisional ABI | done ([ADR 0002](decisions/0002-jvm-target-and-abi.md)) |
| 2 | Adversarial Java fixtures | done ([fixtures](../fixtures/README.md)) |
| 3 | Sketch versioned stubs | in review ([ADR 0008](decisions/0008-stubs.md)) |
| 4 | Compare bytecode tooling with tiny emitters (needs a JDK 25 or ASM; installing is allowed when needed) | not started |
| 5 | Minimal round trip: source, typed IR, bytecode, Java; choose the compiler's language | not started |

## After v1 (not scheduled)

Persistent collections, tuples, extension functions, a Gson-like `decode[T]` built on annotations, channels and mutex
wrappers, a formatter and language server, a package manager. See the non-goals in the charter.
