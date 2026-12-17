# 0015: Uira is an independent language that runs on the JVM

Status: **accepted** (owner decision, 2026-12-08).
Amended by [ADR 0021](0021-leave-java-interop.md) (accepted 2026-12-17): the independence stays, and Java interop is no longer a goal.

## Context

M0 to M2 built mostly the Java boundary (stubs, nullness contracts, arrays, varargs). The owner worried that Uira was drifting into
"a simpler way to write Java". The owner's aim is their own programming language: fast, statically typed, no null problems, none of Java's
problems, a Go-like concurrency model, a good standard library, usable by other people. Rounds 38 to 40 with Codex and a reading of Kof
(github.com/KofLang/Kof4j) informed this decision.

## Decision

1. **Option B**: an independent modern language on the JVM. Java interop is a feature, bounded and sound, not the destination.
2. **Independence means no outside bug can block us while we wait for a fix** (owner's definition): the user-visible standard library never
   exposes Java types; Java sits behind `uira.runtime`; collections, algorithms and channels are written in Uira; the runtime ships
   pre-compiled with a pinned JDK; compiler and bytecode are ours (no `javac`, no third-party bytecode library); tests run on more than one
   JDK; the IR stays free of JVM details. A bug inside the JVM itself can only be worked around or patched.
3. **Concurrency**: one keyword `spawn`, structured scopes by default, `Channel[T]`, `select` later and blocking; JDK 25 baseline.
4. **Speed**: erasure plus selective primitive specialization; own collections; checked arithmetic by default with explicit wrapping.
5. **Tools**: own `uira` CLI now; Gradle only as an adapter; modest package system without a public registry in v1.
6. **Roadmap**: M2 close the boundary, M3 core, M4 runtime and library, M5 distribution, M6 v1.0 (see the CHARTER).
7. The CHARTER is rewritten (draft 3): concurrency keywords, the package manager, tuples and extensions are no longer non-goals.

## Consequences

- M2 items 20 to 24 are cut to the sound subset; arrays stay as the interop type (ADR 0014) and the daily types are the own collections.
- Keeping native code in Harpia avoids two backends before either has users.
- Risks recorded in `rounds/40-codex.md`: building everything at once, convincing but wrong AI-generated concurrency code, performance
  claims without measurements, an unstable ABI, and no outside users before v1.
