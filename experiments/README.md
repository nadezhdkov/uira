# Experiments

Throwaway code that answers a design question. Nothing here is the compiler.

## `bytecode/` (M0 task 4)

The same four classes (a static method with a branch and type annotations, a record, a sealed class and its subclass) are
emitted by two libraries, then loaded with `-Xverify:all` and checked through plain Java reflection by `Verify`.

| File | What it does |
|---|---|
| `AsmEmitter.java` | Emits the classes with ASM 9.11.1 (`COMPUTE_FRAMES`). |
| `CfaEmitter.java` | Emits them with the JDK 25 Class-File API (`java.lang.classfile`), targeting class file version 65 (Java 21). |
| `Verify.java` | 13 checks per emitter: results, both branches (so frames are exercised), `@Nullable`/`@NonNull`/`@Rune` read back through `AnnotatedType` including the type path `List<@Rune Integer>`, the `Signature`, record components, sealed permits. |
| `MergeProbe.java` | The frame hazard of a compiler: merging two classes of the program being compiled. |

`make bytecode` runs it. It needs a JDK 25 (`JAVA25`, default `~/.local/jdks/25/bin`) and the ASM jar (`ASM`, default
`~/.local/jdks/lib/asm-9.11.1.jar`, from Maven Central). See [ADR 0009](../docs/decisions/0009-bytecode-emitter.md).
