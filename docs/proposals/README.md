# Proposals

Seven design documents written by the owner on 2026-12-11 (in Portuguese). They are proposals, not decisions: each says so itself.
They are **not copied here yet**: the repository is written in English, so each is translated when its ADR is written.
The ADR for a proposal is the contract; the proposal is the source.

| Proposal | What Uira takes | Status | Where it goes |
|---|---|---|---|
| Minimal Syntax | New syntax: no `fn`, `:=`, `var`, `->`, `when`, `public` / `private`, primary constructors | **chosen by the owner** (ADR 0021) | ADR 0022 (grammar), then M3 |
| Type System | `Byte`..`Double`, `Decimal`, `BigInt`, `Rune`, `?T`, conversions by intent, checked overflow | direction; details proposed | ADRs in M3 (replace parts of ADR 0005) |
| Collections | Own collections, immutable by default, `.mutable()` / `.freeze()`, ranges, lazy sequences | direction; replaces ADR 0006 | ADR in M3 |
| Concurrency | `spawn`, `scope`, `Channel`, cooperative cancellation, deadlines; `select` last | matches the CHARTER; M4 | M4 |
| Networking and HTTP | HTTP and TCP in the standard library over the JDK, typed errors, problem details; `uira.web` separate | proposed; M4 and later | M4+ |
| Komodo | Derives (`@Builder`, `@Copy`, `@ToString`, `@Sensitive`), `apply` composition | interesting, **not urgent** | after the standard library |
| Native Architecture | Nothing now; the IR stays backend-independent | **not adopted**: JVM stays (ADR 0021) | reconsider only with a prototype and benchmarks |

Known conflicts to settle in the ADRs: explicit `Ok(...)` against success injection (ADR 0003); `!T` as `Result[T, Error]` against
`Throwable`; the HTTP status helper `continue` clashes with the keyword; route templates `{id}` clash with string interpolation;
`type Handler = ...` aliases and `defer` are used by the networking proposal before they are specified.
