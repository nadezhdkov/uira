# Language reference

**Status: design, partly implemented.** This page will describe what the compiler accepts, as Harpia's reference does. Each section says where the
decision lives and whether it is *proposed*, *provisional* or *open*; the prototype implements most of the first rows (see
[prototype/README.md](../../prototype/README.md)). A tour in one example that runs is in [docs/02-tour.md](../02-tour.md).

| Section | Decision | Status |
| ------- | -------- | ------ |
| Declarations: `name Type`, functions without a keyword, `-> T`, `class A(x Int) : B`, `self`, primary constructors | [ADR 0022](../decisions/0022-minimal-syntax-grammar.md) (replaces [ADR 0013](../decisions/0013-declaration-syntax.md)) | implemented in the prototype |
| Files, packages, modules, visibility (public by default, `private`) | [ADR 0004](../decisions/0004-visibility.md), [ADR 0022](../decisions/0022-minimal-syntax-grammar.md) | implemented in the prototype |
| `:=`, `var`, expressions, control flow, `when` | [CHARTER](../../CHARTER.md) section 3 | proposed |
| Numbers, overflow, `+%`, `Rune`, strings | [ADR 0005](../decisions/0005-numeric-semantics.md) | proposed |
| Strings: `"{x}"`, `r"..."`, `"""..."""` | [CHARTER](../../CHARTER.md) section 3 and 6 | proposed |
| `?T`, `some`, `none`, `??`, `.expect()` | [ADR 0001](../decisions/0001-boundary-guarantees.md) (its Java parts are gone: [ADR 0021](../decisions/0021-leave-java-interop.md)) | implemented in the prototype ; `?Int` and `?Long` too (not inside a list or an array) |
| `Result`, `!T`, `Ok`, `Err`, `?`, `fail`, the own `Error`, success injection only at `return` | [ADR 0003](../decisions/0003-results-and-success-injection.md), [ADR 0023](../decisions/0023-errors-as-values.md) | implemented in the prototype |
| Records (with methods and interfaces) and enums | [ADR 0002](../decisions/0002-jvm-target-and-abi.md), [ADR 0022](../decisions/0022-minimal-syntax-grammar.md) | implemented in the prototype |
| Collections: `[T]`, `MutList` | [ADR 0006](../decisions/0006-collections.md) (JDK views, to be replaced by own collections: [proposals](../proposals/README.md)) | implemented on `java.util` classes behind the closed `Core` table; own collections come in M3 |
| Java arrays: `Array[T]`, checked reads, varargs | [ADR 0014](../decisions/0014-java-arrays.md) | removed by [ADR 0021](../decisions/0021-leave-java-interop.md) |
| Calling an overloaded Java method: subtyping, then boxing, the most specific wins | [ADR 0017](../decisions/0017-java-overload-resolution.md) | removed by [ADR 0021](../decisions/0021-leave-java-interop.md) |
| Lambdas `{ x -> ... }` for Java functional interfaces (generic ones with exact type arguments) | [ADR 0018](../decisions/0018-lambdas.md) | removed by [ADR 0021](../decisions/0021-leave-java-interop.md); a lambda is U0901 |
| A class implementing a Java interface (`class C : Callbacks.Handler`), parameters checked on entry | [ADR 0016](../decisions/0016-implementing-java-interfaces.md) | removed by [ADR 0021](../decisions/0021-leave-java-interop.md); a Java type after `:` is U0240 |
| Classes, interfaces, `open`, `override` | [ADR 0022](../decisions/0022-minimal-syntax-grammar.md) | implemented in the prototype |
| Generics, variance, wildcards | [ADR 0002](../decisions/0002-jvm-target-and-abi.md) | proposed |
| Java interop: nullness, exceptions | [ADR 0001](../decisions/0001-boundary-guarantees.md), fixtures removed | removed by [ADR 0021](../decisions/0021-leave-java-interop.md); the fixtures are removed |
| Stubs: contracts for Java libraries | [ADR 0008](../decisions/0008-stubs.md) | removed by [ADR 0021](../decisions/0021-leave-java-interop.md) (`--stub` is gone) |
| Annotations | [ADR 0002](../decisions/0002-jvm-target-and-abi.md), [ADR 0012](../decisions/0012-annotations.md) | removed by [ADR 0021](../decisions/0021-leave-java-interop.md); `@Name` is U0103, they come back after the core |
| M1 feature and operator matrix | [m1-matrix.md](m1-matrix.md) | historical: the M1 plan |
| Concurrency: scopes as a library | [CHARTER](../../CHARTER.md) section 3 | provisional |

When a section is described here it gets an example that is compiled by the tests. Error codes: [error-codes.md](error-codes.md).
