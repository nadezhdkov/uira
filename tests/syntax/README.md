# Syntax fixtures (ADR 0022)

Programs written in the minimal syntax of [ADR 0022](../../docs/decisions/0022-minimal-syntax-grammar.md), **before** the parser migration. Same shape as the
[M1 corpus](../m1/README.md): `ok/<case>/` has `*.uira` and `expected.out`; `bad/<case>/` has `*.uira` and `expect` (one `CODE file:line` per line, exactly these errors).

**Status: nothing here compiles yet.** `make syntax` only checks that the cases are well formed and that every expected code is defined in
[error-codes.md](../../docs/language/error-codes.md). The expected outputs and error lines were written by hand from the ADR; when the parser exists they are checked against what
it reports, and any change is read as a change to the ADR. U0103 to U0105 are reserved for this grammar and not produced by any compiler yet.

| Case | What it pins down |
|---|---|
| `ok/functions` | no keyword, block and `= expr` bodies, `Unit` without `->` |
| `ok/bindings` | `:=`, `name Type = v`, `var`, assigned later, compound assignment |
| `ok/visibility` | public by default, `private` on a declaration, fields private by default |
| `ok/classes` | primary constructor, defaults, `open`/`override`, an interface requirement without `override`, `self` |
| `ok/records_enums_when` | records, enums with data, `when` with and without a subject |
| `ok/errors` | `!T`, `Ok`/`Err` without a prefix, `?`, `fail`, success injection at `return`, an own `Error` |
| `ok/nullable` | `?T`, `some`, `none`, `??`, the whitespace rule of `user ?User = ...` |
| `ok/control_flow` | `if` as a value, `for`, `while`, `break`, `continue` |
| `bad/old_*` | the old grammar (`fn`, `let`, `match`, `=>`, `pub`, `init`, `this`, `x: T`) gets U0103 or U0101 |
| `bad/visibility_section`, `bad/local_function` | U0105, U0104 |
| `bad/reassign_immutable`, `bad/shadowing` | U0214, U0206 |
| `bad/unit_body_with_value`, `bad/return_value_without_arrow` | U0202: no `->` means `Unit` |
| `bad/private_other_file`, `bad/when_not_exhaustive`, `bad/override_missing`, `bad/extend_final` | U0502, U0212, U0225, U0218 |
