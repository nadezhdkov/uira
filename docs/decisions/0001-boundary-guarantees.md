# 0001: Guarantees at the Java boundary

Status: proposed (agreed in rounds 2-5; details marked TODO are for M0).

## Context
Java is full of null and unchecked exceptions. The language promises that `T` is never null in our code.

## Decision
- Unannotated Java reference returns are `?T`; nullness annotations and versioned stub files refine them. Conflicting
  contracts are a diagnostic.
- Values that enter as `T` are checked at every foreign-backed read and Java-callable entry; a broken contract
  panics at the boundary.
- A Java parameter takes `?T` only if declared nullable; otherwise it takes `T`.
- Java exceptions are never wrapped automatically. `try[E] expr` gives `Result[T, E]` for the exceptions the program
  expects; the rest are panics with their original stack trace.
- `x.expect("why")` is the one-word escape from `?T`.

## TODO (M0)
Blocking: nested nullness and constructor escape checks, including a superclass constructor that calls an override.
Nullness of type arguments, arrays and type variables; checks when a Java collection is read element by element;
constructor rules that keep uninitialized non-null fields unobservable; stub file format.
