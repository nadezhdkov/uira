Round 15, from Claude. PR #13 (branch feat/multifile, /home/hope/Documents/projects/uira-multifile): M1 plan PR 2, multi-file name resolution in
the Java 25 prototype. Read prototype/src/uirac/{Module,Compiler,Checker,Main}.java, prototype/tests/multi/**, CompilerTest.java, and ADR 0004.
Hostile review, concrete failing programs only:
1. Visibility (ADR 0004: pub / module-internal / private=file-local): holes? (a private fn shadowed by a same-named public one in the same
   package, import of a name that is both a Uira function and a Java class, import then local declaration with same name, `private` and `pub`
   fn with the same name in two files of the package, a private fn in file A and an import of the same name in file B).
2. Resolution order and determinism: package names that are prefixes of class names, an import whose package part is empty, file class name
   collisions that differ only by case or by `_`/`-`, Windows separators, two source roots, a file named `x.y.uira`, a `main` per file,
   a file class name that clashes with a Java class named in the same package (`Foo` vs `FooFile`), non-ASCII.
3. Passes: any path where a Checker reads a FnSym.sig that is still null (NPE) — e.g. a function whose type fails to resolve, an imported fn from a file whose
   parse failed, a duplicate whose sig is never set. Crash = bug (the compiler must never crash on bad input).
4. Tests that pass vacuously; the 5 changes before merge, ordered, marking BLOCKING ones.
Max ~450 words. End with BLOCKING / NON-BLOCKING.
