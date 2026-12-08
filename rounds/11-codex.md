**Pick Java 25, with a compiler process separate from Gradle.** Rust familiarity is a substantial advantage, but JVM interoperability—not parsing—is this project’s largest implementation risk.

Three deciding reasons:

1. **Read and write share supported tooling.** The Class-File API handles parsing, generation and frames; ADR 0009 already demonstrates the difficult hierarchy-resolution case. It does **not** implement Uira’s generic substitution, nullness interpretation or stub reconciliation for you. ([API](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/classfile/ClassFile.html))
2. **Lowest immediate setup cost.** JDK 25 is installed; `javac` and `jar` suffice. Kotlin adds an unfamiliar language and toolchain without improving class-file capabilities.
3. **One portable compiler artifact.** CLI, Gradle subprocess and later LSP can share Java code without a native release matrix.

The strongest objections: the owner’s Rust experience may outweigh Java’s library advantage in frontend productivity; requiring a second JDK creates genuine installation, CI and offline-build friction.

**Rust’s actual bill:** source or implement constant-pool decoding, modified UTF-8, descriptors, generic signatures, annotation target/type paths, records, sealed/nest/module attributes, and robust unknown-attribute handling. Add JAR/multi-release selection and JMOD extraction/indexing. Writing requires constant-pool construction, instruction layout, branch widening, exception tables, maximum stack/locals, and verifier-compatible frame dataflow—including uninitialized objects and hierarchy merges. Library coverage and maintenance: **unverified; no crate recommendation**.

Both languages still need classpath resolution, Java type semantics and versioned-stub conflict diagnostics. A Rust frontend could outsource class-file work to a Java helper, but that creates a protocol and two implementations to distribute.

Use a thin JVM Gradle plugin invoking Rust through `ExecOperations`, with declared inputs/outputs and structured diagnostics. Costs: platform binaries, download/cache integrity, process startup, cancellation and incremental-build coordination. JNI adds native loading, lifecycle complexity and daemon crash exposure; it buys little here.

**Java runtime separation is acceptable only if explicit.** “API available since 24” does not mean a compiler built normally with Java 25 runs on 24: its class files require 25. Supporting 24 requires deliberately targeting and testing 24.

Loading that compiler inside a JDK17/21 Gradle daemon fails with `UnsupportedClassVersionError`; targeting older bytecode cannot conjure the missing API. Compile the plugin adapter for the supported daemon baseline and launch the compiler using a separately selected JDK25 toolchain. A project toolchain declaration alone does not change the daemon. Gradle officially supports Java25 toolchains from 9.1.0; provisioning also needs configured repositories or an installed JDK. ([Compatibility](https://docs.gradle.org/current/userguide/compatibility.html), [toolchains](https://docs.gradle.org/current/userguide/toolchains.html))

`java -jar` is real distribution, not runtime provisioning. `jlink` bundles a runtime but requires platform artifacts and security updates. Native Image is plausible, not an M0 prerequisite: prove Class-File API compatibility and dynamic-feature metadata first. ([jlink](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jlink.html), [Native Image](https://www.graalvm.org/latest/reference-manual/native-image/metadata/))

Self-hosting does not change today’s pick: preserve a reproducible seed compiler and behavioral tests. A JVM-hosted Uira compiler can eventually call the same Java API.

Smallest convincing proof:

1. Parse one real `.uira` function; reject an ill-typed variant.
2. Import a generic, annotated Java method from a separately built jar.
3. Resolve target-JDK21 classes from its jmods, not host-JDK25 APIs.
4. Apply one versioned stub; reject a conflicting contract.
5. Produce inspectable typed IR with call, null check, branch and return.
6. Emit version65 with computed frames; Java21 calls it under `-Xverify:all`.
7. Assert success and hostile-null failure; inspect emitted metadata.
8. Launch through a thin Gradle adapter on JDK21 using compiler JDK25.

At M1, switch to Rust only if measured frontend productivity dominates **and** its backend passes this corpus. If deployment alone fails, switch Java to ASM/JDK21 first.

PICK: Java 25