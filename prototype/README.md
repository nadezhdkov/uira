# Prototype compiler

The compiler of the repository today: `.uira` source, typed IR, JVM class files (version 65, Java 21), written in Java 25
([ADR 0010](../docs/decisions/0010-compiler-language.md)), about 5,500 lines in `src/uirac/`. It is a prototype: it proves the design and it is evolved into the
real compiler, which is why its files are named by stage. It reads the minimal syntax of [ADR 0022](../docs/decisions/0022-minimal-syntax-grammar.md).

```sh
make roundtrip      # needs JDK 21 (default), JDK 25 (JAVA25=..., default ~/.local/jdks/25/bin), make
```

Run by hand (the compiler runs on Java 25, the program on Java 21):

```sh
~/.local/jdks/25/bin/java -cp build/roundtrip/compiler uirac.Main run \
    --jdk /usr/lib/jvm/java-21-openjdk --rt build/roundtrip/rt prototype/tests/run/orders
```

Commands: `uirac [build] [--ir] -d OUT src` writes class files (`--ir` prints the typed IR), `uirac check src` reports errors
and writes nothing, `uirac run [--jdk HOME] [--rt DIR] src [-- args...]` builds and runs. `src` is a file or a folder (every `.uira` below it);
`--jdk` (only for `run`: it finds the `java` that runs the program) defaults to `$UIRA_JDK`, then `$JAVA_HOME`. The compiler itself reads no JDK. Exit code: 0, 1 for diagnostics, 2 for usage.

## The subset

`package`, `import`; functions without a keyword (`name(a Int) -> T { ... }` or `= expr`), public unless `private`; `Int`, `Long`, `Bool`, `String`,
`Unit`, `?T` with `some`, `none`, `??` and `.expect(...)`; `:=`, `var`, assignment, `if` as a statement and as a value, `while`, `for` over a range or a list,
`break`, `continue`, checked `Int` arithmetic (`+%` wraps); string interpolation; records and enums with data; classes (final unless `open`, primary
constructor in the header, `override`, interfaces); records with methods and interfaces; `when` on enums, `Result`, `?T`, numbers and strings, and `when { cond -> v }`;
`!T`, `Result[T, E]`, `Ok`, `Err`, `?`, `fail`, with the own `Error` of the prelude ([ADR 0023](../docs/decisions/0023-errors-as-values.md)); lists `[T]`, `MutList`, `MutMap`, `MutSet`
(on `java.util` classes behind the `Core` table, to be replaced by own collections), `names.sort()`, a short list of `String` methods, `Int.parse(text)` (a `!Int`); the prelude `print` and `println`; `main()`. Everything else is not parsed or is U0901, with a message that names the milestone.
The old syntax (`fn`, `let`, `match`, `=>`, `pub`, `this`, `init`) is U0103.

## Several files

`uirac ... src`: a folder is every `.uira` below it. The files are one **module** ([ADR 0004](../docs/decisions/0004-visibility.md)): every top-level function is
visible to every file of the module, except `private` ones (file-local). Resolution order for a bare name: this file, then the other files of the
same package, then imports. `import pkg.name` brings a function or a type of another package (U0208 when there is none). A file `order_items.uira` becomes
the class `OrderItemsFile` of its package (U0501 when two files collide). All files are prepared (imports, signatures) before any body is checked, so forward and
mutual references work in any file order. A file that does not parse is reported and the others are still checked. Files are processed in name order and
diagnostics are sorted by file, line, column and code, so the result does not depend on the order the files are handed over in (tested by compiling every case in both orders).
A `private` function hides a visible one of the same name only in its own file; a visible name is declared once per package.

## The stages

| Stage | File | What it does |
|---|---|---|
| Parser | `Parser.java`, `Syntax.java` | Source to syntax tree; U0101 to U0105 |
| Module | `Module.java`, `Compiler.java` | The units, the top-level functions and types of each package, the order of passes, the prelude (`Error`: checked, never emitted); U0207, U0501 |
| Core | `Core.java` | A closed table of `String`, the boxes and the `java.util` types behind `[T]` and the `Mut*` collections, with the members a program may call and their nullness (no JDK class is read: [ADR 0021](../docs/decisions/0021-leave-java-interop.md)); replaced type by type by own types in M3 |
| Checker | `Checker.java` | Names, types, nullness and flow narrowing, classes, `Result`; builds the typed IR |
| Typed IR | `Ir.java` | Resolved slots, exact members, explicit `checked` calls; printed by `--ir` |
| IR verifier | `IrVerifier.java` | Checks the invariants the emitter relies on (scopes, types, call shapes, returns); a violation is U0999, a compiler bug, never emitted bytes |
| Emitter | `Emitter.java` | Class file version 65, frames by the library, `@Nullable`/`@NonNull` type annotations, `Boundary.nonNull` checks, `Math.addExact` |

## Tests

`make roundtrip` builds the compiler and the runtime, then runs, with every check counted:

- `IrVerifierTest`: invalid IRs built by hand, each of which the verifier must reject, and valid ones.
- `RunTest`: every program of `prototype/tests/run/` and `tests/m1/ok/` is compiled, run, and its output compared with `expected.out`; in `corpus` mode it runs the cases of `tests/m1` and `tests/syntax` that the parser passes (`passing.txt`, `passing-bad.txt`: `make syntax`).
- `CompilerTest`: every program of `prototype/tests/bad/` must give exactly one error with a given code and line (one test per error code); the typed IR of `run/result_prelude` is compared with `golden/result_prelude.ir`
  (`UIRA_BLESS=1 make roundtrip` regenerates it, then read the diff); the parser and the checker are cut at every character of the syntax programs and must never crash or hang.
- Java 21 callers (`prototype/tests/java/*Caller.java`, `-Xverify:all`) that call the emitted classes of `prototype/tests/multi/ok/*` (records, enums, classes, results, several files).

## Known shortcuts

The members of `String` and of the collections are the few in `Core.java`; `Long` fields and components are U0901 (`Long` works in locals, parameters and results); there are no generics or function types (a lambda is U0901);
a list is not covariant (`[Rect]` is not a `[Shape]`); `when` patterns are one level deep (`Ok(Lookup.Found(o))` does not parse); an interface has no default methods and no
`:` for interfaces; a record has no fields in its body. `Int` overflow and division by zero are a `uira.rt.Panic` through `uira.rt.Ints`. `Boundary` and the annotations of the
hand-written runtime of ADR 0002 come from `runtime/`.
