# Architecture overview

**Status: planned. Only the M0 prototype exists (`prototype/`, about 1000 lines, a tiny subset).** The compiler will be written in
**Java 25** ([ADR 0010](../decisions/0010-compiler-language.md)). This page names stages, not files.

Uira turns `.uira` source into JVM class files directly: no Java source in between, no `javac`.

```text
source ──lexer──▶ tokens ──parser──▶ AST ──checker──▶ typed IR ──emitter──▶ class files ──▶ jar
                                          ▲
                       Java class files ──┴── stubs (nullness contracts)
```

| Stage | What it does |
| ----- | ------------ |
| Lexer, parser | Text to a syntax tree. It reads the whole language, even what the compiler cannot build yet. |
| Java reader | Reads the class files on the classpath: descriptors, `Signature` attributes, annotations, wildcards. Gives each Java member its Uira type (`?T` for unannotated returns, `out`/`in` for wildcards). |
| Stubs | Versioned files that say what a Java library's annotations do not (for example "this method never returns null"). A conflict between two contracts is a diagnostic. Format: M0 task 3. |
| Checker | Resolves names, checks types, nullness, `match` exhaustiveness, success injection and `?` propagation. Builds the typed IR. |
| Typed IR | A small IR that represents calls, boundary checks, catches and returns. It exists from M0; it is not multi-backend infrastructure. |
| Emitter | IR to class files (Java 21 target), following [ADR 0002](../decisions/0002-jvm-target-and-abi.md). Bytecode tooling is compared in M0 task 4. |
| Runtime | `uira-runtime`: `Result`, `Panic`, `Boundary`, `Unit`, marker annotations. No dependencies. |
| Tooling | A CLI that takes sources and a resolved classpath, and a thin Gradle plugin. A formatter and a language server come later. |

## What is fixed already

The bytecode shape, which Java sees: records are Java records, enums are sealed classes, `Result` is a sealed class,
nullness is carried by type-use annotations that survive in jars. It is tested by `fixtures/` with the ABI written by hand
(`make fixtures`).

## Principles

- The boundary with Java is where the language's promises are kept, so it is checked at run time and visible in types.
- The emitted code is ordinary Java to a Java reader: tools, frameworks and debuggers see nothing foreign.
- A feature the compiler does not support is an error that names the milestone, never a crash.
