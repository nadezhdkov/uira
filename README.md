<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/uira-banner-dark.svg">
    <img src="docs/assets/uira-banner-light.svg" alt="Uira: a small language for the JVM, for backend services" width="960">
  </picture>
</p>

<h3 align="center">A small language for the JVM, for backend services.<br>No null surprises, failures as values, its own language.</h3>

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
  <img src="https://img.shields.io/badge/status-prototype-38bdf8" alt="Status: prototype compiler">
  <img src="https://img.shields.io/badge/target-JVM%2021-64748b" alt="Target: JVM 21">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-a78bfa" alt="License: GPL-3.0"></a>
</p>

Uira (pronounced "wee-RAH", from Tupi *uirá*, "bird") is a statically typed language that compiles straight to JVM
bytecode. A newcomer can write a service in it without thinking in Java classes: no null surprises, recoverable
failures as values, and one small syntax. The JVM is the platform it runs on, not a library it exposes: Java interop is
not a goal ([ADR 0021](docs/decisions/0021-leave-java-interop.md)).

> **A prototype compiler exists, and the language is not ready.** It reads the syntax below, checks it and writes JVM
> class files, but there is no standard library, no concurrency, no formatter and no `uira` command yet. The design
> is in the [charter](CHARTER.md) and the [decisions](docs/decisions/), the [roadmap](docs/roadmap.md) says what comes
> next, and the decisions of the owner that are still marked *proposed* are noted as such.

## The promise

- **Non-null means non-null.** A `T` is never null. Absence is `?T`, written `some(x)` and `none`, read with `when`
  or `??`.
- **Recoverable failures are values.** `Result[T, E]`, or `!T` for short, where the error is an `Error` of Uira (a
  message and a cause, no stack trace); `Ok(...)`, `Err(...)` and `?` pass values and errors up. A panic is a bug,
  it ends the program and keeps its stack trace, and it is not an `Error`.
- **Tasks have structured lifetimes.** Planned, not started (M4): virtual threads, scopes and channels.

What it does not promise (panics, deep immutability, race freedom, reflection-heavy frameworks) is in
[docs/01-purpose.md](docs/01-purpose.md).

## A taste

This program runs today: it is the test [`prototype/tests/run/orders`](prototype/tests/run/orders/main.uira).

```uira
package orders

record Order(id Int, customer String)

record NotFound(id Int) : Error {
    message() -> String = "no order {id}"
    cause() -> ?Error = none
}

enum Lookup {
    Found(order Order)
    Missing
}

parse(raw String) -> !Int {
    if raw == "1" { return 1 }
    if raw == "2" { return 2 }
    if raw == "9" { return 9 }
    return fail("not a number: {raw}")
}

find(id Int) -> Result[Lookup, NotFound] = when id {
    1 -> Ok(Lookup.Found(Order(1, "Ana")))
    2 -> Ok(Lookup.Missing)
    _ -> Err(NotFound(id))
}

describe(raw String) -> !String {
    id := parse(raw)?
    lookup := find(id)?
    return when lookup {
        Lookup.Found(o) -> Ok("found {o.customer}")
        Lookup.Missing  -> Ok("missing")
    }
}

main() {
    for raw in ["1", "2", "9", "x"] {
        when describe(raw) {
            Ok(text) -> println(text)
            Err(e)   -> println(e.message())
        }
    }
}
```

It prints `found Ana`, `missing`, `no order 9` and `not a number: x`. `parse` and `find` can fail, and their types say
so; `?` passes an error up without converting it; the `when` over `Lookup` must cover every case, and so must the
`when` over a `Result`. A record can implement an interface, and `Error` is one.
More in the syntax [fixtures](tests/syntax/README.md) and in the [grammar](docs/decisions/0022-minimal-syntax-grammar.md).

## Where things stand

| Piece | State |
| ----- | ----- |
| Charter, decisions, documentation structure | written (drafts; decisions are marked proposed, provisional or accepted) |
| Java is not a goal, the JVM stays the backend ([ADR 0021](docs/decisions/0021-leave-java-interop.md)) | decided by the owner, still marked proposed; the Java boundary is being removed from the compiler |
| The minimal syntax ([ADR 0022](docs/decisions/0022-minimal-syntax-grammar.md)): functions without a keyword, `:=`, `when`, public by default, primary constructors | decided by the owner, still marked proposed; the parser reads it, fixtures in [`tests/syntax/`](tests/syntax/README.md) (`make syntax`) |
| Errors as values with an own `Error` ([ADR 0023](docs/decisions/0023-errors-as-values.md)) | decided by the owner, still marked proposed; implemented in the prototype |
| Prototype compiler in Java 25: parser, checker, typed IR, verifier, JVM class files ([`prototype/`](prototype/README.md)) | works for the subset above: `Int`, `Long`, `Bool`, `String`, `?T`, records, enums with data, classes and interfaces, `when`, `!T`, lists; `make roundtrip` |
| Runtime jar without dependencies ([`runtime/`](runtime/README.md)) | small: `Result`, `Error`, `Failure`, checks, `Panic` |
| JDK-backed collections (`MutList`, `MutMap`, `MutSet`) | work, and are to be replaced by own collections (M3) |
| ABI on the JVM ([ADR 0002](docs/decisions/0002-jvm-target-and-abi.md)) | provisional, tested with the hand-written fixtures (`make fixtures`) |
| Standard library, generics, concurrency, formatter, language server, `uira` command | not started |

No performance claims are made until there are benchmarks. The compiler is written in Java 25.

## The design in one table

| Question | Decision |
| -------- | -------- |
| Null | `?T`; a `T` is never null; `some`, `none`, `??` |
| Errors | `Result[T, Error]`, `!T`, `Ok`, `Err`, `?`, `fail`; panics are separate and keep their stack trace |
| Data | `record` (it can have methods and implement interfaces), `enum` with data, exhaustive `when` |
| Classes | final unless `open`; a primary constructor in the header; `override` for a concrete `open` method; interfaces |
| Collections | `[T]` is read-only; `MutList` and friends today, own collections planned (M3) |
| Numbers | `Int` is 32-bit and panics on overflow; `+%` wraps; `Rune` is a Unicode scalar |
| Visibility | public by default, `private` on a declaration; a module is a build artifact |
| Java | no interop: the JVM is the backend, the JDK is reached only through `uira-runtime` |
| Concurrency | virtual threads, scopes as a library; no new keywords (planned) |
| Not in v1 | tuples, extensions, overloads, macros, reified generics, a package manager |

Why each one, and what is still open: [CHARTER.md](CHARTER.md) (parts that still describe Java interop or the first syntax are marked superseded).

## Repository

| Path | What is there |
| ---- | ------------- |
| [`CHARTER.md`](CHARTER.md) | vision, decisions, non-goals, milestones |
| [`docs/`](docs/README.md) | the language documentation (design stage), [architecture](docs/architecture/overview.md), [workflow](docs/development/workflow.md), [testing](docs/development/testing.md), the [error codes](docs/language/error-codes.md) |
| [`docs/decisions/`](docs/decisions/) | numbered decision records |
| [`docs/proposals/`](docs/proposals/README.md) | the owner's design documents (collections, concurrency, types, HTTP) that are not decided yet |
| [`prototype/`](prototype/README.md) | the prototype compiler and its tests (`prototype/tests/`) |
| [`runtime/`](runtime/README.md) | `uira-runtime`, the jar every program links to |
| [`tests/`](tests/syntax/README.md) | the syntax fixtures and the executable corpus |
| [`fixtures/`](fixtures/README.md) | the hand-written ABI and Java test programs of M0 (frozen: Java interop is gone) |
| [`changelog/`](changelog/) | one file per version |
| [`rounds/`](rounds/) | the discussion between Claude and Codex that produced the design, as it happened |
| [`NAMES.md`](NAMES.md) | how the name was chosen |
| [`LICENSE`](LICENSE) | GNU GPL v3 |

## Try it

```sh
make syntax      # the syntax fixtures: the programs the parser must accept and the errors it must give
make roundtrip   # builds the prototype compiler and runs all its tests
make fixtures    # the hand-written ABI of M0; needs only a Java 21 JDK and make
```

`make roundtrip` needs a Java 21 JDK, a Java 25 JDK (`JAVA25=`, default `~/.local/jdks/25/bin`) and `make`. The compiler
runs on Java 25 and programs run on Java 21. Once it is built, run a program with:

```sh
~/.local/jdks/25/bin/java -cp build/roundtrip/compiler uirac.Main run \
    --jdk /usr/lib/jvm/java-21-openjdk --rt build/roundtrip/rt prototype/tests/run/orders
```

`--jdk` is the Java 21 JDK the program runs on; change both paths to where your JDKs are.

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
