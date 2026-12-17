# 0017: Calling an overloaded Java method: Java's most specific rule

Status: **proposed** (2026-12-08, after M2 PR 20; owner chose this over keeping the old behaviour or reporting every ambiguity).
**Superseded by [ADR 0021](0021-leave-java-interop.md)** (accepted 2026-12-17). Kept as the record of what was learned.

## Context

The prototype took the overload whose parameters had *exactly* the argument classes, with `Object` accepting any reference. A `String` passed to
`kind(Object)` and `kind(CharSequence)` silently ran the `Object` one, where Java runs the most specific. The same program gave U0204 when the
argument was held in a variable typed as the interface. PR 20 let a program class stand for its Java interfaces, which made the divergence reachable
for Uira classes too.

## Decision

1. **Phases** (JLS 15.12.2): first the overloads applicable by *subtyping* (a class or interface of the classpath or of the program for a supertype,
   `null` for any reference) and `Int` to `Long` widening; only if none applies, those that also need *boxing* (`Int`, `Bool`, `Long` for an `Object`);
   only then varargs, by the same two phases.
2. **Within a phase the most specific overload wins**: the applicable one whose every parameter is at least as specific (a subtype, or `Int` for `Long`)
   as the same parameter of every other. Several equally specific ones (the same parameters seen through different owners) are one.
3. **No most specific overload is U0204** (`two(Handler, Object)` against `two(Object, Handler)` for two handlers; `amb(String)` against `amb(StringBuilder)` for `null`).
4. **Subtyping of Java classes is known to the checker, the assignment rules and the IR verifier** (`JavaIndex.subtype`): a `String` is a `CharSequence`
   in a call, in `let x CharSequence = "s"` and in `==` between the two.

## Consequences

- `which(Both())`, with `which(Object)` and `which(Handler)`, runs the `Handler` one, and so does a variable typed `Handler` (it was U0204).
- `num(1)` with `num(long)`, `num(int)` and `num(Object)` is `num(int)`; `num(1L)` is `num(long)`; `num(true)` is `num(Object)`.
- No other corpus or prototype test changed its choice; the one expectation that did change is PR 20's `which(Both())` (it was `object`).
- A parameter Java declares as a type variable (`set(T)`) that a receiver's type argument turns into a primitive (`Box<Long>`) still needs the boxing
  phase, so `set(long)` wins over `set(T)` whatever the order in the class file.
- Varargs compare one parameter per argument (fixed ones, then the element type repeated), so overloads of different arity compare fine.
