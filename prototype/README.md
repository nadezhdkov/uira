# Prototype compiler (M0 task 5)

The smallest compiler that does the whole round trip: `.uira` source, typed IR, a Java 21 class file, called from Java. It is a
prototype: it proves the design and the choice of Java 25 ([ADR 0010](../docs/decisions/0010-compiler-language.md)), and it is **evolved** into the M1 compiler (its
class-file code and tests stay; the single-file assumptions are replaced), see the roadmap. About 1000 lines in `src/uirac/`.

```sh
make roundtrip      # needs JDK 21 (default), JDK 25 (JAVA25=..., default ~/.local/jdks/25/bin), make
```

Run by hand: `java -cp build/roundtrip/compiler uirac.Main --jdk /usr/lib/jvm/java-21-openjdk --cp lib.jar --stub x.stub --ir -d out file.uira`
(`--ir` prints the typed IR).

## The subset

`package`, `import`, `pub`/`private fn` with `Int`, `Bool`, `String`, `?String`, `Unit` and any imported Java class as a type; `let`, `if`/`else`,
`return`; integer, string and boolean literals, `null`; `+ - < > <= >= == !=`; calls to functions of the same file, static Java
methods (`Integer.parseInt(s)`) and instance Java methods (`s.length()`), the prelude `print`/`println` (Int, Bool, String) and `fn main()`. Everything else is not parsed or is U0901.

## Several files

`uirac ... -d out <file-or-folder>`: a folder is every `.uira` below it. The files are one **module** (ADR 0004): every top-level function is
visible to every file of the module, except `private` ones (file-local). Resolution order for a bare name: this file, then the other files of the
same package, then imports. `import pkg.name` brings a function of another package, or a Java class when no such function exists
(U0208 when it is neither). A file `order_items.uira` becomes the class `OrderItemsFile` of its package (U0501 when two files collide).
`private` is a private static method; everything else is public (module-internal is public until the compiler-only marker of ADR 0004 exists).
All files are prepared (imports, signatures) before any body is checked, so forward and mutual references work in any file order. A file that
does not parse is reported and the others are still checked. Files are processed in name order and diagnostics are sorted by file, line, column and code, so the result does not depend on the order the files are handed over in (tested by compiling every case in both orders). A `private` function hides a visible one of the same name only in its own file; a visible name is declared once per package.

## The stages

| Stage | File | What it does |
|---|---|---|
| Lexer and parser | `Parser.java`, `Syntax.java` | Source to syntax tree; U0101, U0102 |
| Module | `Module.java`, `Compiler.java` | The units, the top-level functions of each package, the order of passes; U0207, U0501 |
| Java reader | `JavaIndex.java` | Reads classes with `java.lang.classfile` from the **target JDK's runtime image** (`jrt:/`, never running it), jars and folders; applies stubs ([ADR 0008](../docs/decisions/0008-stubs.md) subset); U0401 to U0404 |
| Checker | `Checker.java` | Names, types, nullness and flow narrowing; builds the typed IR |
| Typed IR | `Ir.java` | Resolved slots, exact Java members, explicit `checked` calls; printed by `--ir` |
| IR verifier | `IrVerifier.java` | Checks the invariants the emitter relies on (scopes, types, call shapes, returns); a violation is U0999, a compiler bug, never emitted bytes |
| Emitter | `Emitter.java` | Class file version 65, frames by the library, `@Nullable`/`@NonNull` type annotations, `Boundary.nonNull` checks, `Math.addExact` |

## Tests

`tests/ok/greetings.uira` is compiled with two stubs, then `tests/java/Caller.java` (plain Java 21, `-Xverify:all`) calls it: 37 checks.
`tests/multi/ok/calls` (5 files, 2 packages) is called by `tests/java/MultiCaller.java` (10 checks); the 15 folders in `tests/multi/bad` each have an `expect` file with every `CODE file:line` the compiler must print, exactly and the same on every run.
`tests/java/IrVerifierTest.java` (34 checks) builds 30 invalid IRs by hand, each of which the verifier must reject, and 4 valid ones.
`tests/java/CompilerTest.java` (68 checks) compiles the 16 programs in `tests/bad/`, each of which must produce exactly one error with a given
code and line, and compares the typed IR with `tests/ok/greetings.ir` (`UIRA_BLESS=1 make roundtrip` to regenerate it, then read the diff).

## Known shortcuts

Stubs are read without library coordinates or versions (type paths, `field` and `override` are read since M2 PR 18). Nullness annotations in Java classes are
read by simple name; `@NullMarked`-style defaults are not.
`Int` overflow and division by zero are a `uira.rt.Panic` through `uira.rt.Ints`. No `Result`, lambdas or `double`. A class may implement a non-generic Java interface (ADR 0016). Java arrays are `Array[T]`
(ADR 0014): they come from Java and go to Java, since Uira cannot create one yet; `char[]`, `byte[]`, `short[]`, `float[]` and `double[]` are not expressible.
Overloads follow Java: subtyping and `Int` to `Long` widening, then boxing, then varargs packing; the most specific wins, otherwise U0204 ([ADR 0017](../docs/decisions/0017-java-overload-resolution.md)). `Boundary` and the annotations come from `fixtures/abi-ref`, the
hand-written runtime of ADR 0002.
