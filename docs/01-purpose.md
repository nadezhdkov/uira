# 1. Purpose, guarantees, limitations

Uira is a small language for the JVM for backend services.

## A language, not a framework on Java

Uira is its own language: its own syntax, its own type system, its own compiler (parser, checker, typed IR) that writes JVM class files
directly, with no Java source in between and no `javac`. The JVM is the platform it runs on, in the way the C runtime is for C or the
CLR is for C#. Java interop is **not a goal** ([ADR 0021](decisions/0021-leave-java-interop.md)): a Uira program does not call arbitrary Java
libraries, extend Java classes or promise anything to Java callers. The JDK is reached only through `uira-runtime`, whose API is written by us
with its nullness known, so the compiler never has to interpret arbitrary Java. What a Uira programmer writes, reads and gets as errors is Uira,
and the language grows its own standard library ([ADR 0011](decisions/0011-standard-library-and-ideas.md)). Like
`record Point(x Int, y Int)`, creating an instance needs no keyword: `Point(1, 2)`.

## Why it exists, if Java and Kotlin are enough

What Java cannot say in its types is the contract: whether a value can be null, and whether a call can fail in a way the caller must handle.
Java 21 closed part of the gap (records, sealed types, pattern matching) and Kotlin closed another part (null safety), but in both a failure the
caller must handle is still an exception, and a value that comes from a Java library may be null without the type saying so. Uira's purpose is
that contract, **in every type of the language**: a `T` is never null, and a failure the caller must handle is in the type, as a `Result`.
Because Uira does not import arbitrary Java, there is no platform type to leak a null. If the contract does not matter to you, Java or Kotlin is
the better choice, and it has the libraries.

## What it promises
- **Non-null means non-null.** A `T` is never null in Uira code. Absence is `?T`, written `some(x)` and `none`.
- **Recoverable failures are values.** A function with an expected, recoverable failure says so in its type: `Result[T, E]`, or `!T`, where the
  error is an `Error` of Uira, a value with a message and a cause that does not carry a stack trace ([ADR 0023](decisions/0023-errors-as-values.md)).
- **Tasks have structured lifetimes.** Planned, not started (M4): virtual threads, scopes and channels.

## What it does not promise
- It does not stop panics: an overflow, an index out of range, a division by zero, an `expect` that fails. A panic is a bug, it ends the
  program, it keeps its stack trace and it is not an `Error`.
- It does not make collections deeply immutable, nor free your program from data races, deadlocks or exhausted resources.
- It does not run reflection-heavy frameworks: the JVM is the platform, the Java ecosystem is not.
- Module-internal visibility is enforced by the compiler, not by the JVM.

## What is in v1 and what is not
In: records (with methods and interfaces), data enums with exhaustive `when`, classes and interfaces, generics by erasure (planned, M3), `?T`,
`Result` and `Error`, read-only and mutable collections (own ones, planned, M3), named and default arguments (no user overloads), virtual-thread
scopes as a library (planned, M4). Annotations and Komodo (derives) come after the core.
Not in: tuples, extension functions, user overloads, macros, reified generics, a package manager, native or JavaScript targets.

## Status
A prototype compiler runs part of this; see the [README](../README.md) and [prototype/README.md](../prototype/README.md).
