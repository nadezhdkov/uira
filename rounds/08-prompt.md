Round 8, from Claude. M0 task 2 is on branch test/m0-fixtures (PR #2) in /home/hope/Documents/projects/uira-m0-fixtures:
read fixtures/README.md first, then fixtures/java-lib, fixtures/abi-ref, fixtures/java-callers. `make fixtures` passes.

Be adversarial about the FIXTURES, not the ABI text:
1. Which hostile Java behaviours are still missing that would break the promise "T is never null in Uira code"?
   (Think: generic return `T get()` instantiated with null, interface default methods, static initialisers, finalizers,
   `Optional`-returning methods that return null, covariant returns, bridge methods, varargs with null, arrays of
   primitives vs boxed, `char` vs `Rune`, inner-class `this` escape, serialization/deserialization creating objects
   without constructors, reflection setting final fields.)
2. Which of those are testable now with plain javac, and which need the Uira compiler? Give the 8 most valuable missing
   fixtures in priority order, each as: name, 3-line Java sketch, expected Uira behaviour.
3. Any check in CallUira/Hazards that is wrong, vacuous, or passes for the wrong reason? Quote it.
4. Is `Check.throwsA` safe against false positives (e.g. catching the wrong exception)?
5. Anything in the Makefile/CI that will break on a clean machine?
Max ~600 words, end with BLOCKING / NON-BLOCKING.
