# 0021: Java interop is no longer a goal; the JVM stays as the backend; the syntax changes

Status: **accepted** (owner, 2026-12-17). It was written on 2026-12-15 as the owner's direction; the owner accepted it with the whole line of work that followed (the grammar of
ADR 0022, the errors of ADR 0023, the removal of the Java boundary). This ADR amends [ADR 0015](0015-independent-language.md) and supersedes the interop parts of the CHARTER (draft 3, sections F1, F3 and 6.2).
What was open when it was written is listed below with its outcome.

## Context

ADR 0015 made Uira an independent language on the JVM, with Java interop "a feature, bounded and sound". M2 then spent most of its items
on that boundary: nullness read from class files, stubs, arrays, implementing and extending Java types, lambdas for Java interfaces,
overload resolution and construction safety (ADRs 0001, 0008, 0014, 0016 to 0020). The owner now wants to focus on the language itself and
does not mind losing Java compatibility ("a gente so perde o que fizemos ate agora"). The owner also wrote seven design documents
(collections, concurrency, Komodo, minimal syntax, native architecture, networking and HTTP, type system), summarised in
[`docs/proposals/`](../proposals/README.md).

What hurts is Java *interop*, not the JVM. A native backend (LLVM plus an own runtime) was considered in the owner's native-architecture
document; that document itself records that no prototype or benchmark exists.

## Decision

1. **The JVM stays the only backend.** Reasons: GC, JIT, virtual threads, NIO and TLS already exist and the target is backend services; a
   native backend would need an own GC, scheduler, I/O layer and a TLS and HTTP stack before the language is proven. The IR stays free of
   JVM details, so a native backend remains possible later; it is not planned. Reconsider only with a prototype and benchmarks
   (the checklist of the native-architecture proposal), in its own ADR.
2. **Java interop is not a goal.** Uira no longer promises: calling arbitrary Java libraries, being called by Java, nullness contracts for
   Java types, stubs, Java overload selection, extending Java classes, implementing Java interfaces, Java arrays and wildcard handling.
   The JDK is reached only through `uira-runtime`, whose API is written by us (hand-written, nullness known), so the compiler never has to
   interpret arbitrary Java.
3. **New syntax** (owner's choice), from the minimal-syntax proposal; the M1 syntax kept on 2026-12-08 is replaced. The grammar and the
   migration are their own ADR and PR (see Plan). Direction, in short:
   - functions without a keyword: `sum(a Int, b Int) -> Int = a + b`; parameters are `name Type`;
   - `x := 1` immutable binding, `var x = 1` mutable; `public` / `private` instead of `pub`; `when` instead of `match`, with `->` arms;
   - `:` for inheritance and interfaces, primary constructors in the class header, `package` and `import`;
   - `Ok(...)` / `Err(...)`, postfix `?`, `!T` as shorthand for a result.
4. **Types and collections** follow the type-system and collections proposals as the direction (traditional names `Byte` to `Double`,
   `Decimal`, `Rune`, `?T`; own collections, immutable by default, `.mutable()` and `.freeze()`). This replaces ADR 0006 (`java.util`
   views). Details stay proposals until their own ADRs.
5. **Annotations and Komodo** (derives, `apply` composition) are interesting but **not urgent** (owner). They are scheduled after the
   core and the standard library. ADR 0012 (Java annotations) becomes historical.

## Points that were open when this was written

- **Explicit `Ok(...)`; no success injection.** Decided by the owner on 2026-12-16 in [ADR 0023](0023-errors-as-values.md): a plain value becomes `Ok(value)` only at the `return` of a `!T` function (narrow injection), nowhere else.
- **`!T` is `Result[T, Error]`** with an own `Error` type of Uira instead of `Throwable`; a panic stays separate. Decided and implemented ([ADR 0023](0023-errors-as-values.md)); `try[E]` was removed on 2026-12-16.
- **`Char` and UTF-16 strings** stay on the JVM as storage; `Rune` is the daily type. UTF-8 is a native-backend question only. **Still open**: no decision, and no work depends on it yet.
- **Error codes, ABI (ADR 0002):** emitted classes keep their ABI, and a Java-callable ABI is not a promise (point 2 above). The ABI of ADR 0002 stays provisional. Error codes stay as in `docs/language/error-codes.md`; none is renumbered.

## Consequences

- **M2 is closed as built.** Items 17 to 23 are done and stay in the repository for now, frozen: no new work on the Java boundary. Item 24
  (review of the whole Java guarantee against ADR 0001) is dropped. `make m2` was deleted with the first removal slice (2026-12-16), together with the tests of the Java boundary.
- **The boundary code will be removed** in later PRs, after the new syntax lands, not here: class-file reader for arbitrary libraries,
  stubs (ADR 0008), nullness readers, Java arrays, Java overloads, extending and implementing Java types. The class-file *writer* stays.
- **Superseded by this ADR (accepted 2026-12-17):** ADRs 0001 (the Java part), 0008, 0014, 0016, 0017, 0018, 0019, 0020 and the stub and annotation parts of
  0002 and 0012. They are not deleted: they are the record of what was learned.
- The compiler stays written in Java (ADR 0010); nothing changes there.
- The roadmap is replanned: M2 closed, M3 starts with the new syntax and own collections, M4 the runtime, concurrency and HTTP over the JDK.
- Risk: the owner's proposals are long and mostly unvalidated; each becomes an ADR with fixtures before code. No performance claim is made.

## Plan

1. This PR: ADR 0021, CHARTER draft 4, roadmap, the proposals index. No compiler change.
2. ADR 0022 and PR: the grammar of the new syntax, with accepted and rejected examples as fixtures before the parser changes. Truncation tests stay.
3. Parser, checker and emitter migrated to the new syntax; the corpus rewritten.
4. Remove the Java boundary; add own collections and `uira-runtime` growth.

## As implemented

**Step 4, first slice (2026-12-16).** The owner confirmed that the tests of the Java boundary are deleted: about 120 rejection programs and 26 run cases (annotations, stubs, Java libraries, extending and implementing Java types,
Java arrays, overloads, Java generics and lambdas), the M2 corpus (`tests/m2`, `make m2`) and the Java library of the prototype tests (`prototype/tests/lib`). In the compiler: annotations are gone from the parser, the checker,
the IR, the verifier and the emitter (`@Name` is U0103; U0234 to U0239 are retired), and so are `--cp`, `--stub`, the annotation reader and the classpath reader of `JavaIndex`. Programs now see only the JDK image (`--jdk`).
Rejection programs that only imported a library by habit were kept, with the `import` line blanked so line numbers did not move.

**Step 4, second slice (2026-12-17).** A class extends only Uira classes and implements only Uira interfaces: a Java class or interface after `:` is U0240. `super(...)` to a Java class, the checks of Java interface methods (descriptor, nullness, defaults, final methods),
reading a public field through a Java superclass, writing a public field of a Java class (`Ir.SetJavaField`), the late-read check of fields (`lateRead`, ADR 0020) and `java.io.Serializable` as a supertype are gone. A lambda is U0901 ("no function types", M3): the conversion of a lambda to a Java functional
interface and the classes it generated are gone. `JavaIndex` lost the readers of superclasses, interfaces and overridable methods (`IfaceMethod`).

**Step 4, third slice (2026-12-17).** The compiler reads no class of the JDK. `JavaIndex` (a reader of class files from the target JDK's runtime image) and `java.base.stub` are deleted; `Core` replaces them: a closed table in the compiler of the types the language is built on (`String`, `Object`, the boxes, and the `java.util` interfaces and classes behind `[T]`, `MutList`, `MutMap` and `MutSet`) and of the members a program may call on them (`String`: `length`, `isEmpty`, `trim`, `strip`, `toUpperCase`, `toLowerCase`, `startsWith`, `endsWith`, `indexOf`, `substring`, `repeat`; `MutList`: `add`, `get`, `set`, `size`, `isEmpty`, `contains`, `clear`; `MutMap`: `get`, `put`, `containsKey`, `size`, `isEmpty`, `clear`; `MutSet`: `add`, `contains`, `size`, `isEmpty`, `clear`), each with its nullness written in the table. These are the members the programs of the repository use; the rest of the JDK is not reachable, and the types are replaced one by one by own types in M3.
A Java class cannot be imported (U0208), a type that is not `MutList`, `MutMap` or `MutSet` takes no type arguments (U0203), there are no static calls or fields of Java classes, no `Outer.Inner`, no varargs and no constructors of Java classes. `--jdk` goes only with `run`, to find `java`; `check` and `build` need no JDK. U0401 to U0404 are retired.
Two functions replace the JDK calls the repository's programs made, owner's decision of 2026-12-17: `Int.parse(text)` is a `!Int` (an `Error` with the message `not a number: <text>`; `?Int` does not exist in the prototype yet) and `names.sort()` orders a `MutList` of `Int`, `Long` or `String` in place. Both are runtime functions (`uira.rt.Ints.parse`, `uira.rt.Lists.sort`).
The tests that exercised Java (`panic_java_exception`, `not_in_target_jdk`, `mut_putall`, the Java-importing rejections) are deleted or rewritten with Uira types.

**Not yet removed** (the next slices): the own `String` and collections (M3).

## Step 4, fourth slice (2026-12-17)

`fixtures/` is gone: the hostile Java library (`java-lib`), the hand-written ABI (`abi-ref`), the Java callers `CallUira`, `Hazards` and `JarConsumer`, the `fixtures` target of the `Makefile` and `.github/workflows/fixtures.yml`. The ABI of ADR 0002 is now tested only by the compiler's own output (`make roundtrip`). `Ir.JavaField` stays: it reads a static field of a runtime class (`Unit.INSTANCE`). The `Boundary` checks stay: they guard `T` in the collections of `Core`. No CI workflow exists until the owner decides what to run.
