# 0008: Stub files, the nullness contracts of Java libraries

Status: proposed, **not frozen**. The format is implemented as a prototype checker (`fixtures/stubs/StubReader.java`) and
tested by `StubTest` (42 checks, M0 task 3). The compiler will read the same format from class files instead of by
reflection. A review by Codex (round 10) found the gaps listed under "Not frozen"; what could be fixed now is in the text.
**Superseded by [ADR 0021](0021-leave-java-interop.md)** (accepted 2026-12-17): Java interop is not a goal, `--stub` is gone. Kept as the record of what was learned.

## Context

[ADR 0001](0001-boundary-guarantees.md): an unannotated Java return is `?T`. The JDK and most libraries are unannotated, so
without a way to say more, every call is noisy (`.expect(...)` everywhere). A stub says what the Java types do not: "this
never returns null", "the elements of this list are never null", "this parameter accepts null".

## Decision

### Format

A text file, `.stub`, read line by line, `#` starts a comment. Indentation is part of the syntax (0, 2 and 4 spaces):

```text
stubs 1
library org.example:fx-lib [1.0,2.0)

class fx.Legacy
  fn names ()Ljava/util/List;
    return nonnull
    return<0> nonnull
  fn env ()Ljava/util/Map;
    return<1> nullable
  fn orEmpty (Ljava/lang/String;)Ljava/lang/String;
    param 0 nullable
  field field Ljava/lang/String;
    type nullable
```

- `library <group:artifact> <range>`: the stub applies only to library versions in a Maven-style range (`[1.0,2.0)`,
  `(1.0,)`, `[1.5]`). Outside the range the file is read and checked for syntax and ignored for meaning.
- A member is named by **name and JVM descriptor**: exact, no overload ambiguity, and what the compiler already has in the
  class file. (The prototype of the stub generator, a later tool, writes the descriptor so a person does not have to.)
- A contract is `target [path] nullable|nonnull [override]`. The target is `return`, `param N` (from 0) or `type` (a field).
  The **type path** goes into the type: `<i>` is the i-th type argument, `[]` the element of an array, `?` the upper bound
  of a wildcard (`List<? extends Number>` is `return<0>?`), nested up to 16 steps: `return<0><1>` is the second argument of
  the first argument. A contract without a path is on the type itself.
- **Constructors** are `fn <init> (descriptor)V`. Parameter indices follow the JVM descriptor, so the outer instance of an
  inner-class constructor is `param 0`. A constructor has no `return`.
- Primitives are never null: a contract on one is an error. Varargs are arrays: `param N` and `param N[]`.

### Defaults

With no annotation and no stub: a reference **return** or **field** is `?T`, a **parameter** is `T` (so passing a `?T` is a
compile error), type arguments and array elements are `T` for what Uira reads but checked on read (ADR 0001).

### Where stubs come from

In order, and merged: stubs shipped with the compiler for the JDK and the popular libraries, stubs in the project
(`stubs/` folder), stubs inside a library's own jar (`META-INF/uira/*.stub`), and the nullness annotations that Java
already carries (JSpecify, JetBrains, `javax.annotation`, `fx.*` in the fixtures, ours). Resolving the library version
comes from the jar (`pom.properties` or the manifest).

### Library identity and versions

`library group:artifact range` must match the library being compiled against, by coordinate **and** version, or the file is read
and checked for syntax and then ignored: a stub for another library that names the same class cannot apply. Versions follow
Maven's ordering (`1.0-alpha < beta < milestone < rc < snapshot < 1.0 < sp`); the prototype implements a subset, and the compiler
should adopt `maven-artifact`'s `ComparableVersion`. Text that is not a version is in no range, so a library of unknown
version gets no stubs rather than wrong ones. A singleton range is `[1.5]`; `(1.5)` and empty ranges are invalid.

### Hostile input

A stub file is untrusted. Files over 1 MB, lines over 2000 characters, invalid UTF-8, indices over 4 digits and paths over
16 steps are U0403, never an exception.

### Conflicts

- Two stubs that disagree about the same place: **U0401**, naming both files and lines. Nothing is guessed.
- Two Java annotations that contradict each other (`@Nullable` and `@NonNull`) at a place a stub mentions: **U0401**, even with
  `override`: the library has to be fixed. The reading order of the stubs never changes the result.
- A stub against a Java annotation: **U0401**, unless the stub says `override`: the annotation of a library can be wrong, and
  the stub's author must say so on purpose. A stub that agrees with the annotation is fine.
- A stub that does not match the Java code (no such class, method, descriptor, field, parameter or type path, a primitive
  contract): **U0402**, so a stub for the wrong version of a library is found when the code is built.
- Syntax errors: **U0403**, with the file and line.

## Alternatives

- **Annotations only.** The JDK has none; asking every library to add them does not work.
- **Java-like signatures in the stub** (`List<@NonNull String> names()`): easier to read, but ambiguity with overloads and
  generics makes the parser as hard as a Java parser. A descriptor is exact; a generator tool can show it as Java.
- **Kotlin-style "platform types"** (`T!`): fewer annotations, but it lets a null in without a check, and breaks the
  promise of ADR 0001.

## Implementation (M2 PR 18)

The compiler (`prototype/src/uirac/JavaIndex.java`) reads this format from class files, not by reflection: `fn` and `field` members,
type paths, `override`, the 2000-character line limit, at most 16 steps and 4-digit indices (U0403). A path is checked against the
member's generic `Signature` (the erasure when there is none, or when it hides synthetic parameters); a missing type argument, a step
that is not an array or a wildcard, a `? super` bound, a contract on a primitive, `return` on a constructor or a `void` method, and
`type` on a method (or `return`/`param` on a field) are U0402. The contracts under a member that does not exist are not reported again.
Type annotations in the class file map to the same paths (`List<@Nullable String>` is `return<0>`); a path through an owner type
(`Outer.@A Inner`) is ignored, as item 1 below says. Library coordinates and versions are still not checked.

## Consequences

- A stub is data, versioned with the library, diffable, and checked against the real class, so it cannot silently rot.
- Writing stubs by hand is slow for a big library; a generator (reading the jar and any annotations) and a stub for the JDK
  are needed before M3.
- A stub cannot yet say anything about wildcard bounds, type variables, `throws`, or constructors (a constructor would be
  `fn <init>`). Those are open.

## Not frozen (found by review, still to decide)

1. **Owner types**: `Outer<A>.Inner<B>` needs an owner step; today `<0>` reaches `B` only.
2. **Wildcard lower bounds** (`? super`), type-variable declarations and intersection bounds have no target (explicit U0402).
3. **Annotation semantics**: JSpecify `@NullMarked` and `@NullUnmarked` scopes, parametric nullness of an unannotated type
   variable, and CLASS-retained annotations (JetBrains) that reflection cannot see: the class-file reader must handle them.
4. **Inherited members and bridge or synthetic methods**: a contract is resolved at the declaring class; a propagation policy
   for synthetic methods is still to be written.
5. **Record components** and the canonical constructor, and enum constructors (hidden parameters).

Acceptance tests exist for everything not listed here (exact expected contracts, both reading orders, hostile input).

## Open questions

1. Constructors (`fn <init> ...`), nested and inner classes (`$` in names), and Kotlin or Scala libraries with their own metadata.
2. A stub generator and a stub for the JDK: who writes and maintains them.
3. Should a stub be able to say "never throws a checked exception"? ADR 0001 says exceptions are not part of types.
