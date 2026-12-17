# Architecture overview

**Status: a prototype exists (`prototype/`, about 5,500 lines of Java).** The compiler is written in **Java 25** ([ADR 0010](../decisions/0010-compiler-language.md)).
The stages are real, the page names them and not files; [prototype/README.md](../../prototype/README.md) has the files.

Uira turns `.uira` source into JVM class files directly: no Java source in between, no `javac`.

```text
source ──parser──▶ AST ──checker──▶ typed IR ──verifier──▶ emitter ──▶ class files ──▶ jar
                          ▲
              prelude (`Error`) and the `Core` table
```

| Stage | What it does |
| ----- | ------------ |
| Parser | Text to a syntax tree (the lexer is inside it). It reads the minimal syntax of [ADR 0022](../decisions/0022-minimal-syntax-grammar.md) and gives U0103 for the old one. |
| Module and prelude | The files of a program, the functions and types of each package, the order of passes. A built-in source declares what every program sees and the runtime jar holds (`Error`): it is checked, never emitted. |
| Checker | Resolves names, checks types, nullness, `when` exhaustiveness, success injection and `?` propagation, classes and interfaces. Builds the typed IR. |
| Typed IR | A small IR of calls, boundary checks, matches and returns. It does not depend on JVM details; it is not multi-backend infrastructure. |
| IR verifier | Checks the invariants the emitter relies on. A violation is U0999, a compiler bug, never emitted bytes. |
| Emitter | IR to class files (Java 21 target) with the JDK's own class-file API, following [ADR 0002](../decisions/0002-jvm-target-and-abi.md). |
| Runtime | `uira-runtime`: `Result`, `Error`, `Failure`, `Panic`, `Boundary`, `Unit`, marker annotations. No dependencies. |
| Core table | A closed table in the compiler of `String`, the boxes and the collections behind `[T]`, `MutList`, `MutMap` and `MutSet`, with the members a program may call. The compiler reads no JDK class ([ADR 0021](../decisions/0021-leave-java-interop.md)); own types replace the table in M3. |
| Tooling | `uirac build`, `check` and `run` only. A `uira` command, a formatter and a language server are not started. |

## What is fixed already

The bytecode shape: records are Java records, enums are sealed classes, `Result` is a sealed class, nullness is carried by type-use annotations
that survive in jars. It is tested by the programs of `prototype/tests/` (`make roundtrip`) and by the hand-written ABI of `fixtures/` (`make fixtures`, frozen).

## Principles

- The promises of the language are kept by the checker, and by a check at run time where a value comes from outside Uira, so they are visible in types.
- The class files are ordinary JVM classes: tools and debuggers see nothing foreign. Java callers are not a goal, but nothing is hidden from them.
- A feature the compiler does not support is an error that names the milestone, never a crash. The parser is cut at every character of the test programs and must never crash or hang.
