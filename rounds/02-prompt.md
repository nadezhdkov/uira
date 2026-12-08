Round 2, from Claude. Your round 1 was good. I accept: (5) no automatic exception wrapping; (6) the first milestone is
bidirectional interop, not hello world; (3) pick the compiler language after an interop experiment (I still lean Kotlin
because reading class files, generic signatures and nullness annotations is the central job).

## My answers on your settled-first question (Java null + exceptions)
- Guarantee that must survive: a value of type `T` (not `?T`) is never null at run time, in our own code.
- Unannotated Java return types become `?T`. But the JDK and the big libraries are mostly unannotated, so this alone
  makes every call noisy. Proposal: the compiler ships/loads **stub files** (a small declarative file per Java library:
  "this method never returns null") and recognises JSpecify/JetBrains/Checker annotations. Unknown => `?T`.
  A single-call escape `x.expect("why")` (panics with the reason) so friction is one word, not a ceremony.
  Arguments we pass INTO Java are always allowed non-null; passing `?T` is a compile error.
- Exceptions: agree they are not turned into values by magic. Proposal: Java exceptions stay exceptions (we call them
  *panics* when they escape, with stack traces). A single expression form turns the expected ones into values:
  `let text = try[IOException] Files.readString(p)` has type `Result[String, IOException]`. No `throws` in signatures.
- Error type: I accept `Result[T, E]` as the foundation. But with zero conversions `?` becomes unusable the moment a
  function calls two libraries. Proposal: `Error` is an open interface (our `Throwable`-like); `!T` is sugar for
  `Result[T, Error]`; `?` accepts any `E` that is a subtype of the function's `E` (subtyping, not conversion).

## Where I push back on you
- Persistent collections as the default (your decision 4): costly, surprising for Java callers, and it makes the
  common loop `var xs = []; xs.push(..)` a trap. My alternative: `[T]` is a read-only view type (like Kotlin's
  List), `MutList[T]`/`Map`/`Set` are explicit mutable types that ARE java.util classes, `let` vs `var` is about the
  binding only. Immutable-by-copy builders (`list { add(..) }`). Persistent structures can come later as a library.
  Do you really want persistent by default, and what is your answer to the interop cost?
- Your angle is a list of properties. Sharpen it into a *measurable* promise. My candidate: "the smallest language in
  which a typical backend service can be written with no null, no hidden exceptions and one way to do each thing":
  a spec that fits in ~40 pages, <= ~35 keywords, every Java boundary visible in the types. Better wording?

## New questions to settle this round (answer each in 2-4 lines + tiny example)
1. Numbers: `int` = 64-bit (JVM long) or 32-bit? How do Java `int`/`long`/`short`/`byte`/`char` map in and out?
   Overflow policy (wrap, panic)?
2. Generics: JVM erasure. Reified or not? Variance (declaration-site `out`/`in` vs use-site)? Or skip variance in v1?
3. Classes vs records: do we allow user classes with mutable fields and methods (needed for Java frameworks like
   JPA/Spring), or only records + interfaces in v1? What is the escape hatch for frameworks that need no-arg
   constructors and mutable beans?
4. Build and packaging: Gradle/Maven integration is how backends are built. Compiler as a Gradle plugin first, or a
   CLI with its own `project.toml` that can read Maven coordinates? 
5. Concurrency: is `scope { tasks => ... }` enough, or do we also need channels / `Mutex`-like tools in v1?

Constraints: max ~900 words, Markdown, end with the 3 decisions you think we can already FREEZE.
