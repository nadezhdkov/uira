# 0016: A Uira class implements a Java interface

Status: **proposed** (M2 PR 20, 2026-12-08). Syntax follows ADR 0013: `class Shout : Callbacks.Handler`, no `implements`.

## Decision

1. **A Java interface is a supertype like a Uira one.** `class Shout : Callbacks.Handler { ... }` and `class C : Base, Handlers.Counter`. A
   nested Java class is written `Outer.Inner` (`Callbacks.Handler`) in a type position, as the supertype list and any `let` or parameter type.
2. **The class implements every abstract method**, its own and its superinterfaces' (U0232 otherwise). Default methods need no body.
   `equals`, `hashCode` and `toString` redeclared by an interface are not required.
3. **`override` is required** on each implementing method (U0225), as for a Uira interface, and an `override` with no method to override is U0226.
4. **The signature must match the Java descriptor exactly** (U0229): `Int` is `int`, `String` is `String`; `Integer` is not `Int`.
5. **Nullness at the boundary** (ADR 0001):
   - a parameter Java declares nullable (`@Nullable`, or a stub) must be written `?T`; a non-null `T` there is U0229;
   - an unannotated or non-null Java parameter may be written `T` or `?T`; as `T`, Java can still pass null, so **every Java-callable entry checks
     its non-null reference parameters before the body** (`broken contract at pkg.Class.method(param)`; this is the check the emitter already does
     for every function, method and constructor Java can call);
   - the result may be `?T` unless the Java contract says non-null (U0229); an unannotated Java result accepts either.
6. **A class of the program may be passed where its Java interface is expected**, and held in a variable of that interface type (`let h Handlers.Handler = Shout()`).
   Java overloads are tried with exact classes first; a program class counts as its interfaces only to match a parameter.
7. **Not yet** (U0901): generic Java interfaces or ones with a generic or varargs method (`Supplier<String>`, `Function`, `Hostile.Source<T>`), because
   their methods are erased to `Object` and need bridge methods; extending a Java class; an interface extending interfaces. Lambdas arrive with the
   generic functional interfaces (the next step of M2).

## Consequences

- The corpus case `callback_null_argument` passes: Java calling `handle(null)` is stopped on entry and the body never runs.
- `JavaIndex.abstractMethods` lists what a class must implement; `Module.ClassSym.javaSupers` records the Java interfaces a class implements,
  so the verifier and the emitter know the class is a subtype of them.
