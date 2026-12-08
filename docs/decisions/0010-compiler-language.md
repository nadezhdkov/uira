# 0010: The compiler is written in Java 25

Status: proposed, a **provisional** choice: the prototype supports it but does not prove it. Evidence: the round-trip prototype (`prototype/`, M0 task 5) and round 11 with Codex (`rounds/11-*`).

## Context

M0 asked for the language of the compiler to be chosen after an interop experiment. Candidates: Kotlin, Java, Rust. The owner knows
Rust well (Harpia is a Rust compiler) and is not a Kotlin expert. The compiler must read Java class files (generic signatures,
type annotations, record and sealed attributes, the JDK's runtime image, stubs), write class files with stack map frames, ship as a
CLI and as a Gradle plugin, and later serve an LSP. Users always have a JDK.

## Decision

**Java 25**, built with `javac` and no other toolchain. The prototype is Java 25 and does the whole round trip.

Reasons that decide it:

1. **Reading and writing class files share one supported library** ([ADR 0009](0009-bytecode-emitter.md)): `java.lang.classfile` parsed the
   JDK 21 runtime image (through `jrt:/`, without running that JDK) and wrote the output with frames. The prototype needed no
   dependency. It does not do the hard part for us: generic substitution, nullness interpretation and stub reconciliation are
   Uira's own work in any language.
2. **No second toolchain.** A JDK 25 is enough. Kotlin would add a compiler and a build tool that do nothing the Class-File API does not.
3. **One compiler artifact for the CLI, the Gradle adapter and the LSP**, with no native release matrix. (The Gradle adapter is a separate thin piece built for the daemon's baseline; see Consequences.)

Strongest reasons against, kept on record:

- **The owner's Rust experience** may be worth more in front-end productivity than Java's library advantage.
- **A second JDK** (25, to run the compiler) next to the user's own raises installation, CI and offline-build friction.

What Rust would cost: constant-pool decoding, modified UTF-8, descriptors and generic signatures, annotation type paths, record,
sealed and nest attributes, JAR and JMOD reading, and, for writing, instruction layout, branch widening and a verifier-compatible
frame analysis. Whether a maintained crate covers this is **unverified**; none was evaluated. A Rust front end could call a Java
helper for class files, at the price of two implementations and a protocol.

## What the prototype proved, and what it did not

`make roundtrip` (`prototype/README.md`): a `.uira` file of 22 functions is compiled by the Java 25 compiler against the **JDK 21**
runtime image (supplied with `--jdk`; a program that calls `Math.powExact`, which exists only in JDK 25, is rejected with U0203) and a
separately built jar, with two stub files; plain Java 21 calls it under `-Xverify:all`.

Proved (60 checks): control flow with computed frames; a `?String` checked and then used as `String` (flow typing); Java results
are `?T` unless a stub refines them, and the same file fails without the stubs; a wrong stub is caught **at the call** by a run-time
check (`BoundaryViolation`, with the place); Java passing null to a `String` parameter is caught at entry; Java exceptions pass
through unwrapped; `Int` overflow throws; `@Nullable`/`@NonNull` are read back by reflection; two stubs that disagree, and a stub for
a method that does not exist, are diagnostics (U0401, U0402); 16 rejected programs, one error code each; a typed IR printed and
compared with a golden file; evaluation order, nested returns, branch-local slots, interface static methods and a package-private base
class called through its public subclass. Codex's review (round 12) found two accepted programs that emitted invalid bytecode (a `let` of
a `?T` initialised with `null`, and `null == s`) and an interface static call with the wrong constant; all are fixed and have tests.
Six deliberate defects (no entry check, no call check, `?T` accepted as `T`, no narrowing, the `let` type, the interface flag) were
each caught by the tests.

**Known limits of the Java reader** (found in review, not fixed): public members of public classes only, so package-private and
protected access is not modelled; module exports and readability are ignored in the package-to-module lookup; classpath roots are
searched before platform classes; overrides are matched by full descriptor, so covariant bridge methods are not told apart; default
methods are found breadth-first, not by Java's most-specific rule; varargs are plain arrays and arrays are not supported.

**Not proved**, and so not decided here: generics (`List<T>` substitution and `Signature` parsing), reading Java nullness
annotations, records and enums, `Result` and `?`, lambdas and callbacks, wildcard capture, long/double/arrays, library versions in
stubs, a Gradle adapter running on a JDK 17 or 21 daemon. The Gradle claims below come from the review, not from a run. Also not
measured, and able to reverse the choice: Rust front-end productivity and crate coverage, Kotlin interoperability, interpretation of
generics and type annotations, frame computation over the target classpath's hierarchy, indexing at scale, and offline Gradle deployment.

## Consequences

- The compiler runs on JDK 25 and emits Java 21 class files. A Gradle plugin must compile its adapter for the daemon's baseline and
  launch the compiler with a separate JDK 25 toolchain: a Gradle daemon on JDK 17 or 21 cannot load Class-File API classes
  (Gradle supports Java 25 toolchains from 9.1.0). Plain `java -jar` is a real distribution; `jlink` and Native Image are options
  to test, not assumptions.
- A reproducible seed compiler and behavioural tests are what any future self-hosting needs; nothing here prevents it.

## When to reverse this

At M1, switch to Rust only if measured front-end productivity clearly dominates **and** a Rust back end passes this prototype's
tests. If only deployment fails (the second JDK), the first move is ASM on a JDK 21 compiler, not another language.

## Open questions

1. Which JDK builds and tests run on; whether to bundle a runtime with `jlink`.
2. How the Gradle adapter finds a JDK 25 when the project has none (toolchain provisioning, offline builds).
3. Whether the seed compiler is checked in as a jar or rebuilt from a tagged commit.
