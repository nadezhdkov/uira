**BLOCKING**
- None found.

**NON-BLOCKING**
- [Parser.java:264](/home/hope/Documents/projects/uira-type-syntax/prototype/src/uirac/Parser.java:264): `typeHint()` doesn’t stop at `}` or EOF. `fn f() { var x: Int }` without a trailing newline suggests **`x Int}end of file`**. Stop at both boundaries.
- [ADR 0013:63](/home/hope/Documents/projects/uira-type-syntax/docs/decisions/0013-declaration-syntax.md:63): qualified types are claimed to work, but `fn f(x java.lang.String) {}` fails at `.`. This is an existing limitation; qualify the documentation.
- [ADR 0013:52](/home/hope/Documents/projects/uira-type-syntax/docs/decisions/0013-declaration-syntax.md:52): the new constructor example puts assignment before `super("square")`, violating U0224. Move `super` first.

The other requested cases behaved as intended in probes against the existing build; 386 truncated inputs produced no crashes. All 189 migrated source files preserved strings/comments and changed only declaration colons. Full suite not rerun because it writes files.