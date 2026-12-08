# 0009: The bytecode emitter, Class-File API or ASM

Status: proposed. Evidence: `experiments/bytecode` (M0 task 4). The choice is **tentative until task 5** (the round trip), because it
depends on the language of the compiler.

## Context

[ADR 0002](0002-jvm-target-and-abi.md) fixes what the class files contain: type-use annotations with type paths, `Signature`, `Record`,
`PermittedSubclasses`, stack map frames, class file version 65. The compiler needs a library to write them.

## What was tried

Both candidates emitted the same four classes (`experiments/bytecode`). Both passed the same 13 checks under `-Xverify:all`:
branches and frames, `@Nullable`/`@NonNull`/`@Rune` read back through `AnnotatedType` (including `List<@Rune Integer>` by type
path), the generic `Signature`, a record seen as a record by reflection, and a sealed class with its permitted subclass.

| | ASM 9.11.1 | Class-File API (JDK 25) |
|---|---|---|
| Dependency | one jar (BSD), plus `asm-util` for checking | none: part of the JDK |
| Runs on | any JDK from 8 | the compiler must run on JDK 24 or later (25 is an LTS) |
| Target version | written explicitly (`V21`) | **defaults to the running JDK's version (69)**; every class needs `withVersion(65, 0)` |
| Type annotations | `visitTypeAnnotation(typeRef, TypePath.fromString("0;"), ...)`: the path is a string | typed: `TargetInfo.ofMethodReturn()`, `TypePathComponent.of(TYPE_ARGUMENT, 0)` |
| Record, sealed | visitor calls | attributes as values (`RecordAttribute`, `PermittedSubclassesAttribute`) |
| Frames | `COMPUTE_FRAMES`, needs the classes by name | generated; needs a `ClassHierarchyResolver` |
| Size of the probe | 100 lines | 101 lines |
| Output | same sizes; the bytes differ (constant pool order) | |

The hazard that matters for a compiler (`MergeProbe`): merging two classes of the program being compiled
(`if (c) Circle() else Square()` typed as `Shape`). **Both fail by default**: ASM with `TypeNotPresentException` (it loads the
classes by name), the Class-File API with `IllegalArgumentException: Could not resolve class`. Both are fixed the same way, by giving
the emitter the program's own class hierarchy (override `getCommonSuperClass`, or pass a `ClassHierarchyResolver`; the second
case was run and passes). Either way the compiler needs its own type table, which it has.

## Decision (tentative)

Use the **JDK Class-File API** if the compiler is written in Kotlin or Java: no dependency, typed attributes, supported by the JDK
itself, so a new class file version needs no new library. Keep ASM as the fallback if the compiler has to run on a JDK before 24.

If the compiler is written in **Rust** (the `uira` build would be a native binary), neither applies; an emitter would have to be written
or taken from a crate. No crate was evaluated here. This is a real cost of Rust for this project and goes into task 5.

## Consequences

- The compiler's own build needs JDK 25 (an LTS) while the programs it emits target 21.
- Every emitter entry point sets the class file version explicitly. `Verify` guards it: a class with version 69 fails to load on 21.
- The compiler owns a class-hierarchy table for frames.

## Not measured

Speed and memory of either library; behavior on very large methods (64 KB limit, `goto_w`); `invokedynamic` and
`LambdaMetafactory` emission; the quality of their error messages. None of these is needed for M0. No performance claim is made.
