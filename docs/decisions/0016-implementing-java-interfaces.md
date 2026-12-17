# 0016: A Uira class implements a Java interface

Status: **proposed** (M2 PR 20, 2026-12-08). Syntax follows ADR 0013: `class Shout : Callbacks.Handler`, no `implements`.
**Superseded by [ADR 0021](0021-leave-java-interop.md)** (accepted 2026-12-17): a Java type after `:` is U0240. Kept as the record of what was learned.

## Decision

1. **A Java interface is a supertype like a Uira one.** `class Shout : Callbacks.Handler { ... }` and `class C : Base, Handlers.Counter`. A
   nested Java class is written `Outer.Inner` (`Callbacks.Handler`) in a type position, as the supertype list and any `let` or parameter type.
2. **What the class must write.** Every method of the interfaces and their superinterfaces is a *declaration*; the same name and descriptor
   declared more than once is one group. A group must be implemented (U0232) when a most specific declaration (one no other declaring interface
   extends) is abstract, or when two unrelated defaults compete (the JVM would fail at run time). A default that a child interface supplies for its
   parent's abstract method is therefore not an obligation. `equals`, `hashCode` and `toString` an interface redeclares are ignored.
   The check covers the whole chain: the interfaces of a superclass count, an inherited method must fit the contract of an interface a subclass adds,
   an own override must still fit the contract of an interface its superclass names, and two defaults that meet across a superclass boundary compete
   too. A method is matched to a declaration by name and descriptor; one with the name and arity but another descriptor is U0229 (Uira has no overloads
   of equal arity, so such an interface cannot be implemented while an overload is left abstract).
   The getter and setter generated for a `pub` field count as methods: one with a Java declaration's name and descriptor is U0207 (a nullable field
   would otherwise override a non-null Java default getter).
3. **`override` is required** on a method that implements or overrides any declaration, defaults included (U0225); an `override` with nothing to
   override is U0226.
4. **The signature must fit every declaration of the group** (U0229), so the result does not depend on the order of the supertypes: the same
   descriptor (`Int` is `int`, `Integer` is not `Int`), the same classes and type arguments (a `MutList[Int]` for Java's `List<String>` is rejected,
   as is a read-only `[String]` for a `List<String>` Java may mutate), and the nullness rules of 5.
5. **Nullness at the boundary** (ADR 0001):
   - if any declaration lets Java pass null (`@Nullable`, or a stub) the parameter must be written `?T`;
   - an unannotated or non-null Java parameter may be written `T` or `?T`; as `T`, Java can still pass null, so **every Java-callable entry checks
     its non-null reference parameters before the body** (`broken contract at pkg.Class.method(param)`; the check the emitter already does for every
     function, method and constructor Java can call);
   - the result may be `?T` unless any declaration promises non-null (U0229), default methods included; an unannotated Java result accepts either.
6. **A class of the program may be passed where its Java interface is expected**, and held in a variable of that interface type
   (`let h Handlers.Handler = Shout()`). Java overloads follow Java's most specific rule
   ([ADR 0017](0017-java-overload-resolution.md)): an overload taking the interface wins over one taking `Object`.
7. **Not yet** (U0901): an interface (or a superinterface, even through a specialized child) with a generic method (`<T> T get()`) or any method that
   mentions its class's type parameters, nested ones too (`Supplier<String>`, `Function`, `List<T> items()`, `Hostile.Source<T>`), varargs, or a type the compiler cannot express, because the erased method would need bridge
   methods and Java could receive a value of another type; extending a Java class; an interface extending interfaces. Lambdas arrive with the
   generic functional interfaces (the next step of M2).

## Consequences

- The corpus case `callback_null_argument` passes: Java calling `handle(null)` is stopped on entry and the body never runs.
- `JavaIndex.interfaceMethods` lists every declaration (abstract or default) of an interface hierarchy; `Module.ClassSym.javaSupers` records the Java interfaces a class implements,
  so the verifier and the emitter know the class is a subtype of them.
