# 0008: Stub files, the nullness contracts of Java libraries

Status: proposed. The format is implemented as a prototype checker (`fixtures/stubs/StubReader.java`) and tested by
`StubTest` (M0 task 3). The compiler will read the same format from class files instead of by reflection.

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
  The **type path** goes into the type: `<i>` is the i-th type argument, `[]` the element of an array, nested as deep as
  needed: `return<0><1>` is the second argument of the first argument. A contract without a path is on the type itself.
- Primitives are never null: a contract on one is an error.

### Defaults

With no annotation and no stub: a reference **return** or **field** is `?T`, a **parameter** is `T` (so passing a `?T` is a
compile error), type arguments and array elements are `T` for what Uira reads but checked on read (ADR 0001).

### Where stubs come from

In order, and merged: stubs shipped with the compiler for the JDK and the popular libraries, stubs in the project
(`stubs/` folder), stubs inside a library's own jar (`META-INF/uira/*.stub`), and the nullness annotations that Java
already carries (JSpecify, JetBrains, `javax.annotation`, `fx.*` in the fixtures, ours). Resolving the library version
comes from the jar (`pom.properties` or the manifest).

### Conflicts

- Two stubs that disagree about the same place: **U0401**, naming both files and lines. Nothing is guessed.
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

## Consequences

- A stub is data, versioned with the library, diffable, and checked against the real class, so it cannot silently rot.
- Writing stubs by hand is slow for a big library; a generator (reading the jar and any annotations) and a stub for the JDK
  are needed before M3.
- A stub cannot yet say anything about wildcard bounds, type variables, `throws`, or constructors (a constructor would be
  `fn <init>`). Those are open.

## Open questions

1. Constructors (`fn <init> ...`), nested and inner classes (`$` in names), and Kotlin or Scala libraries with their own metadata.
2. A stub generator and a stub for the JDK: who writes and maintains them.
3. Should a stub be able to say "never throws a checked exception"? ADR 0001 says exceptions are not part of types.
