# Language reference

**Status: design only.** This page will describe what the compiler accepts, as Harpia's reference does. Until a compiler
exists, each section says where the decision lives and whether it is *proposed*, *provisional* or *open*. A tour in one
example is in [docs/02-tour.md](../02-tour.md).

| Section | Decision | Status |
| ------- | -------- | ------ |
| Declarations: `name Type`, `-> T`, `class A : B`, `init`, layout | [ADR 0013](../decisions/0013-declaration-syntax.md) | accepted |
| Files, packages, modules, visibility (`pub`, `private`) | [ADR 0004](../decisions/0004-visibility.md) | provisional |
| `:=`, `var`, expressions, control flow, `when` | [CHARTER](../../CHARTER.md) section 3 | proposed |
| Numbers, overflow, `+%`, `Rune`, strings | [ADR 0005](../decisions/0005-numeric-semantics.md) | proposed |
| Strings: `"{x}"`, `r"..."`, `"""..."""` | [CHARTER](../../CHARTER.md) section 3 and 6 | proposed |
| `?T`, `some`, `none`, `??`, `.expect()` | [ADR 0001](../decisions/0001-boundary-guarantees.md) | proposed |
| `Result`, `!T`, `?`, success injection | [ADR 0003](../decisions/0003-results-and-success-injection.md) | provisional |
| Records and enums | [ADR 0002](../decisions/0002-jvm-target-and-abi.md) | provisional |
| Collections: `[T]`, `MutList` | [ADR 0006](../decisions/0006-collections.md) | proposed |
| Java arrays: `Array[T]`, checked reads, varargs | [ADR 0014](../decisions/0014-java-arrays.md) | accepted |
| Calling an overloaded Java method: subtyping, then boxing, the most specific wins | [ADR 0017](../decisions/0017-java-overload-resolution.md) | proposed |
| Lambdas `{ x -> ... }` for Java functional interfaces (generic ones with exact type arguments) | [ADR 0018](../decisions/0018-lambdas.md) | removed by [ADR 0021](../decisions/0021-leave-java-interop.md); a lambda is U0901 |
| A class implementing a Java interface (`class C : Callbacks.Handler`), parameters checked on entry | [ADR 0016](../decisions/0016-implementing-java-interfaces.md) | removed by [ADR 0021](../decisions/0021-leave-java-interop.md); a Java type after `:` is U0240 |
| Classes, interfaces, `open` | [CHARTER](../../CHARTER.md) section 3 | proposed |
| Generics, variance, wildcards | [ADR 0002](../decisions/0002-jvm-target-and-abi.md) | proposed |
| Java interop: nullness, exceptions | [ADR 0001](../decisions/0001-boundary-guarantees.md), [fixtures](../../fixtures/README.md) | proposed |
| Stubs: contracts for Java libraries | [ADR 0008](../decisions/0008-stubs.md) | proposed, prototype tested |
| Annotations | [ADR 0002](../decisions/0002-jvm-target-and-abi.md) | proposed |
| M1 feature and operator matrix | [m1-matrix.md](m1-matrix.md) | plan, corpus written |
| Concurrency: scopes as a library | [CHARTER](../../CHARTER.md) section 3 | provisional |

When a section is implemented it gets its text here, with an example that is compiled by the tests.
