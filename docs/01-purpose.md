# 1. Purpose, guarantees, limitations

Uira is a small language for the JVM for backend services.

## A language, not a framework on Java

Uira is its own language: its own syntax, its own type system, its own compiler (parser, checker, typed IR) that writes JVM class files
directly, with no Java source in between and no `javac`. The JVM is the platform it runs on, in the way the C runtime is for C or the
CLR is for C#. Being able to call Java libraries, and to be called from Java, is a **feature** that makes the platform's
ecosystem available; it is not the identity. What a Uira programmer writes, reads and gets as errors is Uira, and the language grows its own
standard library where it can give stronger guarantees than Java does ([ADR 0011](decisions/0011-standard-library-and-ideas.md)). Like
`record Point(x: Int, y: Int)`, creating an instance needs no keyword: `Point(1, 2)`.

## Why it exists, if Java libraries are enough

Java already has the libraries. What it cannot say in its types is the contract: whether a value can be null, and whether a call can
fail in a way the caller must handle. Java 21 closed part of the gap (records, sealed types, pattern matching) and Kotlin closed
another part (null safety), but in Kotlin a value that comes from Java is a "platform type" that may be null without the type saying
so, and recoverable failures are still exceptions. Uira's purpose is that contract, **enforced at the boundary with Java**: a `T` is
never null because the compiler checks what Java hands over, and a failure the caller must handle is in the type. A small standard
library exists only where that contract needs it ([ADR 0011](decisions/0011-standard-library-and-ideas.md)); everything else is the Java
ecosystem, used through stubs. If the contract does not matter to you, Java or Kotlin is the better choice.

## What it promises
- **Non-null means non-null.** A `T` is never null in Uira code. Absence is `?T`.
- **Recoverable failures are values.** A function with an expected, recoverable failure says so in its type: `Result[T, E]`, or `!T`.
- **Java libraries stay usable.** Any Java library can be called and Java can call Uira, within the limits below.

## What it does not promise
- It does not stop panics: an unexpected Java exception, a broken Java contract, an overflow, an index out of range.
- It does not make collections deeply immutable, nor free your program from data races.
- It does not make every Java feature look native: reflection-heavy frameworks may need explicit annotations,
  stubs or a class instead of a top-level function.
- Module-internal visibility is enforced by the compiler, not by the JVM.

## What is in v1 and what is not
In: records, data enums with exhaustive `match`, classes and interfaces, generics by erasure, `?T`, `Result`,
read-only and mutable collections, named and default arguments (no user overloads, except the inherited Java signatures a class must implement),
annotations, virtual-thread scopes as a library (virtual threads are provisional).
Not in: tuples, extension functions, user overloads, macros, reified generics, a package manager, native or
JavaScript targets.

## Status
Design only. See [README.md](README.md).
