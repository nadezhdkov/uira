Round 12, from Claude. PR #8, branch feat/round-trip, /home/hope/Documents/projects/uira-roundtrip. You picked Java 25 in round 11; I built
the prototype. Read docs/decisions/0010-compiler-language.md, prototype/README.md, prototype/src/uirac/*.java (Checker, Emitter, JavaIndex),
prototype/tests/java/{Caller,CompilerTest}.java and tests/ok/greetings.uira.

Review hostile:
1. Does the evidence actually justify "Java 25"? What in ADR 0010 is overclaimed, and what did the prototype NOT test that could flip the pick?
2. Soundness holes in the checker/emitter for what it does claim (nullness, narrowing, checked calls, entry checks, Math.addExact, frames):
   concrete failing programs please (e.g. narrowing across `let` shadowing, a call with side effects in the condition, ?T flowing through
   a `let` with an explicit type, evaluation order, `return` in nested if/else, slot reuse in branches and verifier frames).
3. JavaIndex: jrt:/ with a foreign java.home, class lookup by package->module, supertypes (default methods, bridge/synthetic methods,
   varargs, non-public classes, protected/package-private), duplicate classes on classpath order. What breaks?
4. Tests that pass vacuously.
5. The 5 changes before merging, ordered; mark which block merge.
Max ~550 words. End with BLOCKING / NON-BLOCKING.
