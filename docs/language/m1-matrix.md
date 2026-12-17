# M1: feature and operator matrix

**Status: a plan, with its tests written first.** M1 is "Executable core: the CLI compiles multi-file programs with control flow,
records, enums, classes and checked arithmetic; positive and negative tests pass" (CHARTER section 5). This page says exactly what is in
M1, what is not (and which error it gives), and which small decisions this pull request proposes. The acceptance corpus that M1 must pass
is in [`tests/m1`](../../tests/m1/README.md); the gate (`make m1`) runs all of it and passes since PR 15.

## Features

| Feature | In M1 | PR | Where it is decided |
|---|---|---|---|
| Packages, imports across files, forward references and mutual recursion | yes (functions only so far; types with PRs 7 to 9) | 2 | [ADR 0004](../decisions/0004-visibility.md) |
| `pub`, `private`, module-internal | yes | 2 | ADR 0004 |
| `let`, `var`, assignment, local inference | yes | 3, 6 | CHARTER 3 |
| `Int`, `Long`, `Bool`, `Float`, `Double`, `String`, `Unit` | yes | 5 | [ADR 0005](../decisions/0005-numeric-semantics.md) |
| `Short`, `Byte`, `Char`, `Rune`, `Decimal` | not in M1: U0901 | later | ADR 0005 |
| Checked `+ - * / %`, wrapping `+% -% *%`, comparisons, `&& \|\| !` | yes | 5 and 12 (done for `Int` and `Long`; conversions pending) | ADR 0005 |
| Bit operators and shifts | not in M1: U0901 | later | ADR 0005 (open) |
| `if`/`else`, `while`, `for` over a range or a list, `break`, `continue`, `return` | yes | 6 and 13 (done) | CHARTER 3 (loop syntax proposed here) |
| Definite assignment | yes | 6 (done) | CHARTER 3 |
| `?T`, `??`, narrowing, `some`/`none`, `.expect()`, `if` as a value | yes | 3 and 14 (done) | [ADR 0001](../decisions/0001-boundary-guarantees.md) |
| Strings: `"{x}"`, `\{`, `r"..."`, `"""..."""` | yes | 5 | CHARTER 3 |
| Records | yes | 7 and 15 (done) | [ADR 0002](../decisions/0002-jvm-target-and-abi.md) |
| Enums with data, exhaustive `match` | yes | 8 (done: one-level patterns; nested patterns and literal patterns later) | ADR 0002 |
| Classes (final by default, `open`), interfaces, constructors | yes | 9 | CHARTER 3 (constructor syntax proposed here) |
| Calls to Java: static, instance, Java collections (`MutList`, `MutMap`, `MutSet`), shipped stubs | yes | 2 to 9, 15 | ADR 0001, [ADR 0008](../decisions/0008-stubs.md) |
| Annotations: Java annotations on declarations | yes | 10 | [ADR 0012](../decisions/0012-annotations.md) |
| Panics with exit code 1 | yes | 4 | ADR 0001 |
| `Result`, `!T`, `?` | not in M1: U0901 (M2) | M2 | [ADR 0003](../decisions/0003-results-and-success-injection.md) |
| Generics, variance, wildcards | not in M1: U0901. M2 PR 18 reads Java generic signatures whose type arguments are exact class types (`List<String>` is `MutList[String]`); wildcards and type variables keep the raw type | M2 | ADR 0002 |
| Lambdas and callbacks | not in M1: U0901. M2 PR 20: a class implements a Java interface (non-generic), `override fn`, parameters checked on entry ([ADR 0016](../decisions/0016-implementing-java-interfaces.md)); removed on 2026-12-17 by ADR 0021: a Java type after `:` is U0240, a lambda is U0901 | M2 | closed |
| Compiler attributes, `uira.std`, JSON | not in M1 | M3 | ADR 0011, ADR 0012 |

"Not in M1: U0901" means the compiler recognizes the syntax and reports `U0901` naming the milestone; it never crashes and never accepts
the program silently. The corpus keeps one rejected program for each such feature that has not landed.

## Operators, from tightest to loosest

| Level | Operators | Notes |
|---|---|---|
| 1 | `.` `()` `[]` `?.` is not in M1 | call, member, index |
| 2 | unary `-` `!` | `-x` on `Int.MIN_VALUE` panics (checked) |
| 3 | `*` `/` `%` `*%` | `/` and `%` by zero panic; division truncates toward zero; the remainder takes the sign of the dividend |
| 4 | `+` `-` `+%` `-%` | overflow panics; `+%` wraps |
| 5 | `<` `<=` `>` `>=` | numbers only |
| 6 | `==` `!=` | records and enums compare by content; a class by identity unless it overrides `equals` (open) |
| 7 | `&&` | short circuit |
| 8 | `\|\|` | short circuit |
| 9 | `??` | right side evaluated only if needed |

Operands are evaluated left to right. Widening (`Int` to `Long`, to `Double`) is implicit; narrowing is a checked call (ADR 0005).

## Small decisions this pull request proposes

They are what the corpus assumes. Each is confirmed or changed by the pull request named, and the corpus moves with it.

1. **`println(x)` and `print(x)` are the only built-in functions** (a prelude, mapped to `System.out`; a function of the program with the same name wins). Everything else comes from Java. *Implemented in PR 4.*
2. **`fn main()` is the entry point** (it becomes `public static void main(String[])`); `fn main(args Array[String])` would take the arguments ([ADR 0014](../decisions/0014-java-arrays.md) has the type; the entry point is not done). *`fn main()` implemented in PR 4.* It is the program's one entry point in the module being run.
3. **A panic prints `panic: <message>` to standard error and exits with code 1.** *Implemented in PR 4 (`uira.rt.Panic.exit`); an escaping Java exception is a panic named by its class.* Overflow says `integer overflow`, division `division by zero`,
   `.expect(m)` says `m`.
4. **A record's `toString` follows Java's: `Point[x=1, y=2]`.** Java tools and logs then read it the usual way.
5. **Loops: `while cond { }`, `for x in xs { }`, `for i in a..b { }`** (`b` exclusive). *Implemented in PR 6; `for x in xs` over a list `[T]` in PR 13.*
6. **A class constructor is *declared* with `init(params) { ... }` and an instance is created with no keyword: `Dog()`**, as for records
   (`Point(1, 2)`); there is no `new`. `super(...)` calls the parent's constructor; fields are `var`/`let` in the class body.
   Frozen by PR 9 and **accepted by the owner** with [ADR 0013](../decisions/0013-declaration-syntax.md): `init`, `:` for supertypes
   (`class Dog : Animal, Named`), `-> T` results, and `name Type` declarations without `:`.
7. **`xs[i]` is not in M1**; a read-only list is read with `xs.get(i)` (a Java call). The bracket form collides with type application
   (CHARTER 3) and waits for the owner.

## How the corpus is used

Each pull request in the [M1 plan](../roadmap.md) turns its cases on: the corpus runner (PR 11) lists which cases a build is expected to
pass, and a case that is not yet listed is reported as pending, not as a failure. A pull request is not done until its cases pass and
the negative cases it owns produce exactly the expected error codes and lines.
