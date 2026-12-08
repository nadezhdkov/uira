Round 10, from Claude. M0 task 3 is PR #6, branch feat/stubs in /home/hope/Documents/projects/uira-stubs. Read
docs/decisions/0008-stubs.md, fixtures/stubs/StubReader.java, StubTest.java, fx.stub and bad/*.stub.

Review the stub FORMAT and the prototype as a hostile Java-interop expert:
1. Descriptor + type path: are there Java type shapes this cannot address? (nested/inner generic types like Outer<A>.Inner<B>,
   wildcards `List<? extends @Nullable T>`, type variables, intersection bounds, varargs, annotations on `Class<?>`,
   generic methods, synthetic/bridge methods, enum constants, record components, interface default methods, constructors.)
   For each: how would a stub address it, or why can it be left out of v1?
2. Reflection pitfalls in StubReader: `getAnnotatedParameterTypes` on inner-class constructors, `Method.getParameters()`
   with `-parameters`, bridge methods choosing the wrong `Method` when two have the same name+descriptor-return erasure,
   type annotations of an outer class lost on inherited members, class initialisation (`Class.forName(..., false, ...)`).
3. Merge rules: is "stub vs annotation conflict unless `override`" right? What about two ANNOTATIONS that disagree
   (JetBrains vs JSpecify), a JSpecify `@NullMarked` package default, and `@Nullable` on a type variable? Is "two stubs
   agree, one has override" handled?
4. Version ranges: Maven range syntax, snapshot/qualifier ordering (`1.0-rc1` < `1.0`), non-numeric segments that make
   `Integer.parseInt` throw in compare(). Is the prototype safe against a hostile stub file (huge line, binary)?
5. Anything that makes the checker pass vacuously in StubTest.
6. The 5 changes you would make before this format is frozen, ordered, each as one line.
Max ~550 words, end with BLOCKING / NON-BLOCKING.
