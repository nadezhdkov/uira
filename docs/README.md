# Documentation of Uira

Uira is pronounced approximately "wee-RAH", with the stress on the last syllable. Write `uira` in commands and
`.uira` for files.

**Nothing here is implemented yet.** This folder is the design: the pages say what the language is meant to do, and
every page carries a status. When the compiler exists, each page gets a table of what works.

| # | Section | Status |
|---|---|---|
| 1 | Purpose, guarantees, limitations | written: [01-purpose.md](01-purpose.md) |
| 2 | A tour in one service | written: [02-tour.md](02-tour.md) |
| 3 | Installation and first Gradle project | to write (M0) |
| 4 | Files, packages, modules, visibility | proposed: ADR 0004 |
| 5 | Bindings, expressions, control flow | to write |
| 6 | Numbers, strings, Unicode | proposed: ADR 0005 |
| 7 | Functions, arguments, returns | to write |
| 8 | Nullability and patterns | proposed: ADR 0001 |
| 9 | Results, recovery, panics | proposed: ADR 0003 |
| 10 | Records, enums, matching | to write |
| 11 | Collections and mutation | proposed: ADR 0006 |
| 12 | Classes, interfaces, initialization | to write |
| 13 | Generics and variance | to write |
| 14 | Java ABI, nullness, annotations | proposed (provisional until M0 fixtures pass): ADR 0002 |
| 15 | Concurrency and cancellation | to write |
| 16 | Tooling, packaging, compatibility | to write |

Decisions are in [decisions/](decisions/). How we work: [workflow](development/workflow.md) and [testing](development/testing.md). Planned compiler: [architecture](architecture/overview.md). Language reference (design stage): [language/reference.md](language/reference.md), [error codes](language/error-codes.md). Plan: [roadmap](roadmap.md). Owner proposals (syntax, types, collections, concurrency, HTTP, Komodo, native): [proposals](proposals/README.md). The discussion that produced them is in [../../rounds/](../rounds/).
