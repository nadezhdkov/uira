# Documentation of Uira

Uira is pronounced approximately "wee-RAH", with the stress on the last syllable. Write `uira` in commands and
`.uira` for files.

**A prototype compiler exists, and the language is not finished.** This folder is the design: the pages say what the language is meant to do, and
every page carries a status. Examples marked "runs today" are programs of the test suite; the rest is a proposal. What the prototype
does is in [prototype/README.md](../prototype/README.md).

| # | Section | Status |
|---|---|---|
| 1 | Purpose, guarantees, limitations | written: [01-purpose.md](01-purpose.md) |
| 2 | A tour in one service | written: [02-tour.md](02-tour.md) |
| 3 | Installation and first project | to write; today: `make roundtrip` and the [README](../README.md) |
| 4 | Files, packages, modules, visibility | ADR 0004 (provisional), ADR 0022 (accepted: public by default); implemented in the prototype |
| 5 | Bindings, expressions, control flow | to write |
| 6 | Numbers, strings, Unicode | proposed: ADR 0005 |
| 7 | Functions, arguments, returns | to write |
| 8 | Nullability and patterns | proposed: ADR 0001 |
| 9 | Results, recovery, panics | ADR 0003 (amended), ADR 0023 (accepted: own `Error`); implemented in the prototype |
| 10 | Records, enums, matching | to write; records, enums and `when` run today, see the [tour](02-tour.md) |
| 11 | Collections and mutation | ADR 0006 (JDK views) is replaced by own collections, see the [proposals](proposals/README.md) |
| 12 | Classes, interfaces, initialization | ADR 0022 (primary constructors, `open`, `override`); implemented in the prototype |
| 13 | Generics and variance | to write |
| 14 | The JVM ABI: what a class looks like in a class file | provisional: ADR 0002. Java interop, stubs and annotations were dropped by ADR 0021 |
| 15 | Concurrency and cancellation | to write |
| 16 | Tooling, packaging, compatibility | to write |

Decisions are in [decisions/](decisions/). How we work: [workflow](development/workflow.md) and [testing](development/testing.md). Planned compiler: [architecture](architecture/overview.md). Language reference (design stage): [language/reference.md](language/reference.md), [error codes](language/error-codes.md). Plan: [roadmap](roadmap.md). Owner proposals (syntax, types, collections, concurrency, HTTP, Komodo, native): [proposals](proposals/README.md). The discussion that produced them is in [../rounds/](../rounds/).
