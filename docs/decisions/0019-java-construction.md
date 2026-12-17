# 0019: Constructing Java classes

Status: **proposed** (2026-12-09, M2 item 21).
**Superseded by [ADR 0021](0021-leave-java-interop.md)** (accepted 2026-12-17). Kept as the record of what was learned.

## Context

Until now a program could call Java methods but not build a Java object, except `MutList`, `MutMap` and `MutSet` (ADR 0006). Generic reads (`Box<T>.get()`)
need a Java generic class with known type arguments, so construction had to exist.

## Decision

1. **Syntax.** `Name(args)` and `Outer.Name(args)` build a Java class with no type parameters; `Name[A, B](args)` and `Outer.Name[A, B](args)` build a generic one.
   Every type parameter needs an argument (U0202 otherwise, also when a plain class is given some). `Int`, `Long` and `Bool` stand for `Integer`, `Long`,
   `Boolean`; `?T` as a type argument is not supported yet (U0901, as for collections).
2. **Which class.** Public, not abstract, not an interface (U0203). A class of the program, a record or an enum keeps its own meaning.
3. **Which constructor.** Only the class's own public constructors, never a superclass's, chosen like the overloads of a static method (ADR 0017: Java's
   phases, most specific wins, varargs last), with the type arguments in the place of the class's type parameters. A parameter built from a type parameter
   (`Lazy(Supplier<T>)`, `Pair(List<T>)`) is U0901. Parameters follow the nullness rules of every Java call: a `?T` does not pass for a `T`.
   A lambda for a parameter follows ADR 0018.
4. **Result.** A value of the class, never null, typed with the type arguments. What it returns is read as for any generic receiver: `get()` of
   `Cell[String]` is `?String` unless the class file or a stub says `@NonNull`, and then it is checked where it enters (`broken contract at fx.Hostile$Box.get`).
5. **Checked before any code is made.** Each type argument must satisfy every bound of its type parameter (`Bound<T extends Number>` takes `Int`, not `String`,
   U0202); a bound that is another type variable or a parameterised type (`Comparable<String>`) is U0901; an array fits only `Object`. An inner class (a non-`static` member class, which needs an outer instance) is U0901.
6. **Methods with type parameters of their own** are read by erasure (a type variable is its bound, a parameter such as `C<U>` is a raw `C`), so Java's
   constraints between the arguments are not checked. Refused (not callable, U0203): a type parameter mentioned by two parameters (`<U> put(C<U>, U)`),
   bounded by another method type parameter (`<V extends U>`), or bounded by something else while sitting inside another type (`<U extends Number> f(C<U>)`).
   What remains is a call Java itself would reject at compile time: it fails at the first checked read (a `ClassCastException` at the cast to `T`, or a
   broken contract), never as a value of the wrong type that Uira code holds. Review round 57 found these by hand; there may be more.
7. **Not done.** Type arguments Java infers (`Box<>`), `?T` arguments, wildcards, a constructor that mentions a type parameter inside another type, anonymous
   subclasses. Methods with type parameters of their own (`Optional.of`, `map`) stay U0901 until M3; a Java method that returns `Optional<String>` is usable.

## Consequences

The hostile generic fixtures (`Hostile.Box`) can be built and read from Uira. A generic Java class a program builds cannot yet be passed where a Java
method wants a different parameterisation of it (no variance).
