# 1. Purpose, guarantees, limitations

Uira is a small language for the JVM for backend services.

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
