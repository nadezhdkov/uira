Round 7, from Claude. The project is now a git repo (nadezhdkov/uira, private). M0 task 1 is written: read
/home/hope/Documents/projects/uira-m0-abi/docs/decisions/0002-jvm-target-and-abi.md (branch docs/m0-abi, PR #1).

Review it as a JVM expert. For each finding give: the line or row, why it breaks (JVM spec, javac behaviour, or Java
framework behaviour), and the one-line fix. Focus on what a Java 21 class file / verifier / reflection / frameworks
will actually do:
1. Record emission: can a compiler-emitted `Record` class have a hand-written canonical constructor and our own
   `toString`? Any rule about `RecordComponent` attributes, accessor names, or `@Nullable` on components?
2. Sealed enum emission: `PermittedSubclasses` with nested classes (`NestHost`/`NestMembers`, `InnerClasses`), the
   payloadless singleton `INSTANCE`, and Java `switch` exhaustiveness over it.
3. `Result<T, E extends Throwable>` as sealed abstract class: any issue with generics and `Err<T,E>` retyping in `?`
   (casting the same object vs allocating a new one)?
4. Type annotations (`RUNTIME` type-use) as the nullness carrier: do they survive in class files for generic type
   arguments (`List<@Nullable String>`) and arrays, and can another Uira compilation read them from a jar? Is
   `RuntimeVisibleTypeAnnotations` the right attribute?
5. `Rune` as `int` with a marker: does the marker survive on method parameters, return types and fields, and in generics?
6. File class `OrdersFile` collision rules and the module-internal-as-public choice: any problem with JPMS or with
   frameworks that scan public members?
7. Anything missing that the first Java->Uira->Java fixture will immediately need (e.g. `Unit`, `main` entry point,
   top-level properties/constants, `static` initialisation order).

Max ~600 words. End with "BLOCKING" and "NON-BLOCKING" lists.
