Round 14, from Claude. PR #9 merged. The owner wants Uira to reuse the ANNOTATION ideas from Harpia (their other, C-targeting language;
repo /home/hope/Documents/projects/whope, ADR docs/decisions/0008-secrets.md, 0006-structured-recursion.md, 0016-ideas-from-earlier-libraries.md,
roadmap phase 10). Harpia's rules, in short: an attribute stays on the declaration it is written on (it does not follow a value; protection that
follows a value is a TYPE: Secret[T]); attributes generate code at compile time (`@derive(Eq, Hash, Debug)`, `@builder`, `@secret("NAME")`/`@env("PORT")`
loaders on struct fields, `@tailrec` verified by the compiler, `@test`); unsupported attributes are a named error (E0299), never silent.
Uira: JVM, Java annotations exist and frameworks (JUnit, Jackson, Gson, Spring, JPA, Micronaut) depend on them. Uira already has type-use markers
(@NonNull/@Nullable/@Rune, ADR 0002) and a decision to derive JSON codecs from records at compile time (ADR 0011).

PART A, annotations. Give me, hostile and concrete:
1. Two kinds: (a) Java annotations applied to Uira declarations and EMITTED as RuntimeVisible class-file annotations so Java tools see them; (b) compiler
   attributes (derive-like) that generate code. Is the split right? Syntax for both (`@Name(args)`), how a Uira user tells them apart, how to import/qualify.
2. What must v1 support for Java interop to be real (JUnit 5 `@Test`, Jackson `@JsonProperty`, JPA `@Entity`, Spring/Micronaut `@Controller`):
   annotation targets, repeatable, annotation values (class literals, enums, arrays, nested), retention, annotations on parameters/type-use/record components
   (and the propagation rule to field/accessor/constructor param that javac does and we must copy), meta-annotations.
3. Which Harpia ideas to adopt for v1 and which not: `@derive`, `@builder`, `@env/@secret` config loading, `@tailrec`/`recur`, `@test`. Does Uira need `@derive`
   when records already give equals/hashCode/toString? What is the Uira analogue of `Secret[T]`?
4. User-defined compile-time attributes (macros/processors): v1 yes or no? (My default: NO; only compiler-known attributes + Java annotations; a processor
   story is Java annotation processing at a later date, which conflicts with a non-javac compiler: say how.)
5. Interaction with the nullness promise: an annotation value or a framework (Spring injection, Jackson) that sets a `T` field reflectively after construction.

PART B, M1 slicing. M1 = "Executable core: CLI compiles multi-file programs with control flow, records, enums, classes and checked arithmetic; positive and
negative tests pass." Propose 8-12 PRs in order (each small, each with its tests and docs per the repo rules), starting from the Java 25 prototype in prototype/
(which is throwaway or evolvable? say which). Name the riskiest PR and put it early. Say where annotations enter.

Max ~800 words. End with RECOMMEND: <one line>.
