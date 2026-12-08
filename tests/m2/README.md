# M2 acceptance corpus

Programs that call the hostile Java library [`fixtures/java-lib/fx`](../../fixtures/java-lib) and must show the guarantees of [ADR 0001](../../docs/decisions/0001-boundary-guarantees.md):
a Java value that enters Uira code as `T` is never null, whether it comes from a return, a collection or array element, a field, a callback or a generic read. Same layout and
rules as [the M1 corpus](../m1/README.md) (`ok/<case>/main.uira` with `expected.out`, `expected.exit`, `expected.stderr`; `bad/<case>/` with `expect`), and the same status files:
`passing.txt` and `passing-bad.txt` list what the compiler already passes.

A case with a `no-stub` file is compiled without the stub (none needs it since item 18, which taught the stub reader the type paths of `fx.stub`).

`make m2` compiles every case with `--cp build/fx-lib.jar` and `--stub fixtures/stubs/fx.stub`, runs the passing ones on JDK 21 with `-Xverify:all`, and fails while any case is pending.

| Case | What it checks | Needs (roadmap item) |
|---|---|---|
| `unannotated` | an unannotated Java return is `?T`; `@Nullable` parameters accept null | 17 |
| `lying_return` | a `@NonNull` return that is null panics where it enters (`broken contract at fx.NullReturns.lying`) | 17 |
| `null_list_element` | a Java `List<String>` (`poisonedList`, no contract on its elements) is a `MutList[String]` read element by element: a null element panics at the read | 18 |
| `public_field` | a public mutable Java field is a `?T` | 18 |
| `null_array_element` | a Java `String[]` (`poisonedArray`, no contract on its elements) is an `Array[String]`: a null element panics at the read | 19 |
| `boxed_array` | a Java `Integer[]` is read as Ints: a null element panics before it is unboxed | 19 |
| `varargs` | the arguments for `String...` are packed into a non-null array; none, one or many | 19 |
| `callback_null_argument` | a Uira class implementing a Java interface: a null argument from Java is stopped on entry | 20 |
| `generic_read` | `Hostile.Box[String]()`, `get()` returns null although promised: panic | 21 (passes, ADR 0019) |
| `optional_null` | a `@NonNull Optional` that is null is a broken contract | 21 (passes) |
| `try_checked` | `try[IOException]` keeps the same exception object; an unexpected one is a panic | 22 (passes) |
| `result_question` | `Result`, `!T`, `?`, success injection, `fail` | 22 (passes) |
| `constructor_escape` | a Java superclass constructor calls an override before the Uira subclass has set its fields | 23 (passes) |
| `bad/nullable_to_java_param` | passing a `?String` where Java takes `String` is U0301 (passes already) | M1 |
| `bad/contradictory_annotations` | `@NonNull @Nullable` on one member is a conflicting contract (U0401) | 17 |
| `bad/stub_vs_annotation` | a stub that says `nonnull` where the class file says `@Nullable` is U0401 at the call | 17 |

The cases of `try_checked`, `result_question`, `callback_null_argument` and `constructor_escape` use syntax that ADRs 0002 and 0003 propose and the owner has not seen in a program yet; they are
the first thing to confirm when their PR lands. The fixtures that [round 8](../../rounds/08-codex.md) proposed and that are not here yet (deserialization, `Rune`, boxed arrays, varargs,
default-method bridges) join the corpus with the PR that implements them.
