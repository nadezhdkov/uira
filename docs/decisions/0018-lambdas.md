# 0018: Lambdas for Java functional interfaces

Status: **proposed** (2026-12-08, M2 item 20b; generic interfaces added 2026-12-09).
**Superseded by [ADR 0021](0021-leave-java-interop.md)** (accepted 2026-12-17): a lambda is U0901 until the language has function types (M3). Kept as the record of what was learned.

## Context

Java callbacks (`Runnable`, a library's `Handler`) took a class written by hand (ADR 0016). CHARTER section 3 plans `{ x -> ... }` with a trailing block.

## Decision

1. **Syntax.** `{ a, b -> body }`, `{ -> body }` with no parameter. Parameters have no written type. A lambda after a call's `)` (or after a name) on the
   same line is its last argument: `runTwice { -> work() }`. `{` followed by names and `->` is always a lambda, never a block.
2. **Where.** The argument of a Java method whose chosen parameter is a Java interface with exactly one abstract method (default methods do not count).
   Anywhere else it is U0202 (a lambda has no type of its own; a Uira function or constructor takes no lambda yet).
3. **Types.** Parameters and result come from the Java method, as in ADR 0016. The last expression is the value, also at the end of each branch of a last
   `if` with `else`; `return` leaves the lambda. A body that can end without a value is U0210. A name that clashes with a variable is U0206.
4. **Which method.** The one method that a class would have to write (ADR 0016 groups: a default hidden by a child that redeclares it counts), with the contracts of all its declarations merged; the interface must be public. A `break` or `continue` in the body does not see outer loops.
5. **Captures.** Every immutable variable in scope is readable in the body (a copy; a `var` is not captured, so it is U0201 there). `this` is not captured yet.
6. **Overloads.** A lambda fits any reference parameter during overload choice, then must fit the chosen one; two functional overloads (`submit(Runnable)`
   against `submit(Callable)`) are U0204 until the arity and result of the lambda take part.
7. **Generic functional interfaces** (`Function<String, Int>`, `Supplier<String>`, `Callable<String>`, `Predicate`, `Consumer`, `BiFunction`). The Java
   parameter must give an exact class type for every type argument (`Int`, `Long`, `Bool` for `Integer`, `Long`, `Boolean`; `@Nullable` on an argument
   makes it `?T`). A parameter or result of the method that is a type variable has the type argument as its type, nullness included: `Function<String, Int>`
   gives `{ s -> s.length() }` a `String` and wants an `Int`. Everything else is U0901: a wildcard (`Function<? super T, ? extends R>`), a type variable
   (`<T> T poly(Supplier<T>)`), a method with type parameters of its own, a type variable inside another type (`List<T>`), and a method inherited from
   another generic interface (`UnaryOperator<T> extends Function<T, T>`, the mapping of the type variables is not done yet).
8. **Compiled** as a class the compiler writes (`File$LambdaN`) that implements the interface, holds the captures as private fields and checks its entry like
   any Uira class that Java calls. No `invokedynamic`, no JDK internals. For a method that mentions type variables the class has two methods: the
   public one with Java's erased descriptor (`Object apply(Object)`), which stops a null for a non-null type (`BoundaryViolation`, a panic), casts, unboxes,
   and calls a private typed one, and boxes the result.
9. **Exceptions through callbacks.** The compiler adds no `try` and no wrapper: a panic or a Java exception raised inside a lambda leaves it as it is,
   through the Java frames above it, and the Java caller sees the same class. A Java method that throws a checked exception can be called from a lambda
   without declaring it (the JVM does not check), as from any Uira code. There is no conversion of an exception into a `Result` (`try[E]` was removed, ADR 0003).
## Consequences

Callbacks read in one line, also the common `java.util.function` ones when the Java method names its type arguments. Calls whose type arguments Java infers
(`stream.map { ... }`, `Optional.map`) need wildcards and inference and stay U0901 until M3.
