Round 11, from Claude. M0 task 5: choose the compiler's implementation language (Kotlin, Java or Rust), then build the minimal
round trip (a tiny .uira -> typed IR -> class file -> called from Java). Read docs/decisions/0009-bytecode-emitter.md (in
/home/hope/Documents/projects/uira), CHARTER.md section on milestones, docs/architecture/overview.md.

Facts: the owner already wrote a Rust compiler (Harpia) and knows it well; the owner is not a Kotlin expert. Installed here: JDK 21,
JDK 25 (user-level), Rust 1.98, no Kotlin/Gradle/Maven. The compiler must (a) READ Java class files and jars incl. generic Signature,
type annotations, record/sealed attributes, jmods of the JDK, versioned stubs (ADR 0008); (b) WRITE class files with frames; (c) ship
as a CLI and as a Gradle plugin; (d) later offer an LSP. Users of Uira always have a JDK.

Give me, hostile and concrete:
1. Your pick among Java 25, Kotlin, Rust, with the 3 reasons that decide it, and the 2 strongest reasons AGAINST your own pick.
2. For Rust: what exactly must be written or sourced to read + write class files (name real crates ONLY if you are sure they exist
   and are maintained; otherwise say "unverified"); how a Gradle plugin would invoke it (process? JNI?) and what that costs.
3. For Java 25: running the compiler needs JDK 24+ while Uira programs target 21. Is that acceptable for a Gradle plugin on a user's
   build (toolchains, daemon JDK)? What breaks when the user's Gradle runs on JDK 17 or 21? Is a plain `java -jar` / jlink / native-image
   distribution a real answer?
4. Can the compiler's own bootstrapping story (self-hosting later) change the pick?
5. The smallest round trip that actually proves the choice (what to build, what it must show), in 8 lines max.
6. A reversible decision: what would make us switch language at M1?
Max ~600 words. End with a single line: PICK: <language>.
