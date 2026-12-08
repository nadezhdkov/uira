<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/uira-banner-dark.svg">
    <img src="docs/assets/uira-banner-light.svg" alt="Uira: a small language for the JVM, for backend services" width="960">
  </picture>
</p>

<h3 align="center">A small language for the JVM, for backend services.<br>No null surprises, failures as values, Java libraries as they are.</h3>

<p align="center">
  <a href="#the-promise">The promise</a>&nbsp;·&nbsp;
  <a href="#a-taste">A taste</a>&nbsp;·&nbsp;
  <a href="#where-things-stand">Status</a>&nbsp;·&nbsp;
  <a href="CHARTER.md">Charter</a>&nbsp;·&nbsp;
  <a href="docs/roadmap.md">Roadmap</a>&nbsp;·&nbsp;
  <a href="docs/decisions/">Decisions</a>
</p>

<p align="center">
  <a href="https://github.com/nadezhdkov/uira/actions/workflows/fixtures.yml"><img src="https://github.com/nadezhdkov/uira/actions/workflows/fixtures.yml/badge.svg" alt="Fixtures"></a>
  <img src="https://img.shields.io/badge/status-design%20%2B%20M0-38bdf8" alt="Status: design and milestone 0">
  <img src="https://img.shields.io/badge/target-JVM%2021-64748b" alt="Target: JVM 21">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-a78bfa" alt="License: GPL-3.0"></a>
</p>

Uira (pronounced "wee-RAH", from Tupi *uirá*, "bird") is a statically typed language that compiles straight to JVM
bytecode. A programmer who knows Java can read it in a day, and a team can write a service in it without null
surprises, with recoverable failures as values, and with direct interop with the Java libraries they already use.

> **Only a prototype compiler exists (M0).** This repository is the design: the [charter](CHARTER.md), the
> [decisions](docs/decisions/), the [documentation](docs/README.md) and the Java [fixtures](fixtures/README.md) that the
> compiler will have to pass. The example below is the proposed syntax, not a working program.

## The promise

- **Non-null means non-null.** A `T` is never null in Uira code. Absence is `?T`. Java values are checked where they
  cross the boundary.
- **Recoverable failures are values.** `Result[T, E]`, or `!T` for short; `?` passes an error up. Java exceptions are
  never wrapped behind your back: `try[E]` catches the ones you expect, the rest stay exceptions.
- **Java libraries remain directly usable**, within documented limits: call any of them, and be called from Java. What
  Uira emits is ordinary Java to a Java reader: records, sealed classes, annotations.

What it does not promise (panics, deep immutability, race freedom, reflection-heavy frameworks) is in
[docs/01-purpose.md](docs/01-purpose.md).

## A taste

```uira
record Order(id Long, customer String, total Decimal)

enum Lookup {
    Found(order Order)
    Missing
    Invalid(reason String)
}

fn find(db Db[Order], raw String) -> !Lookup {
    let id = raw.toLongOrNull() ?? return Lookup.Invalid("bad id: {raw}")
    let order = (try[SQLException] db.find(id))?   // Java returns Order or null, so this is ?Order
    match order {
        some(o) => Lookup.Found(o)
        none    => Lookup.Missing
    }
}
```

`find` can fail, and its type says so. `db.find` may return null, and its type says so. The `match` must cover every case.
More in [docs/02-tour.md](docs/02-tour.md).

## Where things stand

| Piece | State |
| ----- | ----- |
| Charter, decisions, documentation structure | written (drafts; decisions are marked proposed or provisional) |
| ABI on the JVM ([ADR 0002](docs/decisions/0002-jvm-target-and-abi.md)) | provisional, written by hand and tested with `javac` |
| Java fixtures: a hostile library, four test programs, both directions | [`make fixtures`](fixtures/README.md) |
| Stubs: contracts for Java libraries without nullness annotations ([ADR 0008](docs/decisions/0008-stubs.md)) | format and a prototype checker, tested (M0 task 3) |
| Bytecode tooling comparison ([ADR 0009](docs/decisions/0009-bytecode-emitter.md)), minimal round trip and the compiler language, Java 25 ([ADR 0010](docs/decisions/0010-compiler-language.md)) | done (M0) |
| Standard library policy, derived JSON, single-file run ([ADR 0011](docs/decisions/0011-standard-library-and-ideas.md)) | proposed |
| Annotations and compiler attributes, reusing Harpia's ideas ([ADR 0012](docs/decisions/0012-annotations.md)); the M1 plan ([roadmap](docs/roadmap.md)) | proposed |
| Declarations without `:` (`id Long`), `-> T` results, `:` for supertypes, layout by the formatter ([ADR 0013](docs/decisions/0013-declaration-syntax.md)) | accepted |
| Compiler, runtime jar, formatter, language server, Gradle plugin | not started |

No performance claims are made until there are benchmarks. The compiler is written in Java 25.

## The design in one table

| Question | Decision |
| -------- | -------- |
| Null | `?T`; unannotated Java returns are `?T`; checked at the boundary |
| Errors | `Result`, `!T`, `try[E]`; exceptions are not wrapped; panics keep their stack trace |
| Data | `record` (a Java record), `enum` with data (a sealed class), exhaustive `match` |
| Collections | `[T]`, `List`, `Map` are read-only views; `MutList` and friends are `java.util` |
| Numbers | `Int` is 32-bit and panics on overflow; `+%` wraps; `Rune` is a Unicode scalar |
| Visibility | `pub`, `private`; a module is a build artifact |
| Concurrency | virtual threads, scopes as a library; no new keywords |
| Not in v1 | tuples, extensions, overloads, macros, reified generics, a package manager |

Why each one, and what is still open: [CHARTER.md](CHARTER.md).

## Repository

| Path | What is there |
| ---- | ------------- |
| [`CHARTER.md`](CHARTER.md) | vision, decisions, non-goals, milestones |
| [`docs/`](docs/README.md) | the language documentation (design stage), [architecture](docs/architecture/overview.md), [workflow](docs/development/workflow.md), [testing](docs/development/testing.md) |
| [`docs/decisions/`](docs/decisions/) | numbered decision records |
| [`fixtures/`](fixtures/README.md) | the Java fixtures and the hand-written ABI |
| [`changelog/`](changelog/) | one file per version |
| [`rounds/`](rounds/) | the discussion between Claude and Codex that produced the design, as it happened |
| [`NAMES.md`](NAMES.md) | how the name was chosen |
| [`LICENSE`](LICENSE) | GNU GPL v3 |

## Try the fixtures

```sh
make fixtures    # needs a Java 21 JDK and make; nothing else
```

## License

[GNU GPL v3](LICENSE) for now. One question is open and will be settled before the runtime exists: `uira-runtime` is
linked into every program written in Uira, and under plain GPL that would make those programs GPL too. A linking exception
or the LGPL for the runtime (as Java's own runtime does with the Classpath exception) is the likely answer; see the
open questions in the [charter](CHARTER.md).

The mascot and banners in `docs/assets/` were made with an image generator, see [docs/assets/README.md](docs/assets/README.md).

## Contributing

Work happens in a worktree per task and a pull request per task: see [workflow](docs/development/workflow.md). The rules
in `.claude/rules/` apply to people and to agents alike.

Sister project: [Harpia](https://github.com/nadezhdkov/harpia), a small language that compiles to C.
