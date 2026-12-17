# Syntax fixtures (ADR 0022)

Programs written in the minimal syntax of [ADR 0022](../../docs/decisions/0022-minimal-syntax-grammar.md), **before** the parser migration. Same shape as the
[M1 corpus](../m1/README.md): `ok/<case>/` has `*.uira` and `expected.out`; `bad/<case>/` has `*.uira` and `expect` (one `CODE file:line` per line, exactly these errors).

**Status:** `make syntax` checks that the cases are well formed, then runs the ones the parser passes (`passing.txt`, `passing-bad.txt`); the others are pending, not failing, and join the lists
with the PR that implements them. Today (parser PR 3): 9 of 10 programs and 17 of 18 rejections. Pending: `errors` (a record that is an own `Error`: after the Java boundary is removed) and `bad/old_init` (when `init` goes with it). The expected outputs and error lines were written by hand from the ADR and checked against the parser;
a change to a fixture is a change to the ADR.

| Case | What it pins down |
|---|---|
| `ok/functions` | no keyword, block and `= expr` bodies, `Unit` without `->` |
| `ok/bindings` | `:=`, `name Type = v`, `var`, assigned later, compound assignment |
| `ok/visibility` | public by default, `private` on a declaration, fields private by default |
| `ok/classes` | primary constructor, defaults, `open`/`override`, an interface requirement without `override`, `self` |
| `ok/records_enums_when` | records, enums with data, `when` on an enum and `when` with conditions |
| `ok/when_values` | `when` on numbers and strings |
| `ok/results` | `!T`, `Ok`/`Err` without a prefix, `?`, `fail`, injection only at `return` (passes) |
| `ok/errors` | `!T`, `Ok`/`Err` without a prefix, `?`, `fail`, success injection at `return`, an own `Error` |
| `ok/nullable` | `?T`, `some`, `none`, `??`, the whitespace rule of `user ?User = ...` |
| `ok/control_flow` | `if` as a value, `for`, `while`, `break`, `continue` |
| `bad/old_*` | the old grammar (`fn`, `let`, `match`, `=>`, `pub`, `init`, `this`, `x: T`) gets U0103 or U0101 |
| `bad/visibility_section`, `bad/local_function` | U0105, U0104 |
| `bad/reassign_immutable`, `bad/shadowing` | U0214, U0206 |
| `bad/unit_body_with_value`, `bad/return_value_without_arrow` | U0202: no `->` means `Unit` |
| `bad/private_other_file`, `bad/when_not_exhaustive`, `bad/override_missing`, `bad/extend_final` | U0502, U0212, U0225, U0218 |
