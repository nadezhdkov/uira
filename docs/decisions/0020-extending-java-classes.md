# 0020: Extending Java classes, and construction safety

Status: **proposed** (2026-12-09, M2 item 23). The owner has not confirmed it.
**Superseded by [ADR 0021](0021-leave-java-interop.md)** (accepted 2026-12-17): extending a Java class is U0240. Kept as the record of what was learned.

## Context

ADR 0001 lists "a Java superclass constructor that calls an override" as a blocking hazard: javac sets a subclass's fields after `super(...)` returns, so
an override that Java's constructor calls sees them unset (`null`, even for a field Uira promises is non-null). Until now a Uira class could not extend a
Java class at all (U0901), so the hazard could not be reached, and the corpus case `constructor_escape` could not be written. `fixtures/README.md` first
proposed to store the fields before `super(...)`; that only works for fields with a constant value, so it is not what is built.

## Decision

1. **Extending.** `class C : JavaClass` where the class is public, not final, not an enum, a record, an annotation or an interface, not an inner class
   (U0901: it needs an outer instance), has no type parameters (U0901) and has a public or protected constructor (U0203). A final class, an enum, a record: U0218.
2. **`super(args)`** chooses the constructor like any Java overload (ADR 0017, 0019), protected constructors included; a lambda argument goes to an interface
   parameter (ADR 0018) and cannot see `this`. An inherited method or field used before `super(...)` has returned is U0223, like the class's own. Without `super(...)`, the class must have a
   constructor without parameters that a subclass can call (U0224). Arguments are checked before `this` exists (U0223).
3. **Members.** A public method, a public field or a public method of an interface the Java class names is available on the subclass, called with or
   without a receiver. Protected members are not available yet (not done).
4. **Overriding** is `override fn`, checked like the implementation of a Java interface (ADR 0016): the same descriptor, non-null where Java may pass null is U0229, a final method
   cannot be overridden (U0229), a generic or varargs method is U0901, a missing `override` is U0225, an abstract method (also one an interface of the Java class leaves
   open) must be implemented (U0232). The emitted method is public, which is legal over a protected one.
5. **Construction safety.** Java's constructor may call an override before the subclass's constructor runs, and deserialization builds an object without running
   one. So a read of a non-null reference field of a class that extends a Java class (directly, or through its Uira superclasses), or that implements `java.io.Serializable`,
   **inside a method** (not inside an `init`) is checked, and so is the generated getter of a `pub` field (a subclass, or Java, reads the field through it): a `null` is a `BoundaryViolation` ("broken contract at Late.name: read before the constructor set it"), never a value. An `Int` or `Bool` field read early is its
   default (`0`, `false`), which is a value of its type, not a broken promise; that is what the guarantee allows.
6. **Writing a Java field.** `x.field = v` and `JavaClass.field = v` for a public, non-final field (U0214 for a final one, U0203 for none): the value must fit the type as
   Uira reads it, so a `?T` field takes `null` and a field a contract promises non-null does not. (The corpus case writes `Constructors.observed`.)
7. **Uira's own classes need nothing more**: an `open` class cannot use `this` in its `init` (U0223), so its constructor cannot run an override of a subclass
   before that subclass has set its fields. A test keeps that so (`ctor_escape_uira`).
8. **Not done.** Protected members of the Java class, a generic Java superclass, an inner class, calling `super.method()`, anonymous subclasses, a Java class
   that implements a generic interface whose method the program overrides, `readObject`/`readResolve`, other `Serializable` hooks, and a stub for a Java superclass's contract
   (the contracts the stubs give for its methods are read as for any Java call). A class that overrides a method with another descriptor than Java's is refused (U0229), not bridged.

## Consequences

`constructor_escape` passes: the override that Java's constructor calls panics instead of seeing a `null` `String`. Reading a non-null field of such a class from
a method costs a null test; reads in constructors, in final classes without a Java superclass and of primitives cost nothing (no benchmark: this is a design
statement, not a measurement). The M2 corpus passes 13 of 13; item 24 reviews the gate against ADR 0001.
