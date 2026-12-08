# Error codes

**Status: scheme only; no error exists yet.** Every error has a code, a span and, when possible, a `help` line. Codes are
never reused. The compiler never crashes on bad input: a feature it does not support yet is an error that names the milestone.

| Range | Area |
| ----- | ---- |
| `U01xx` | Syntax: lexer and parser |
| `U02xx` | Names, types and checking |
| `U03xx` | Nullness, results and errors |
| `U04xx` | Java interop: classpath, stubs, boundary |
| `U05xx` | Files, packages, modules and visibility |
| `U09xx` | Not supported yet (names the milestone) |

The first codes are assigned with the checker (M1). Reserved from the design (U0401 to U0403 are already produced by the stub prototype):

| Code | Meaning |
| ---- | ------- |
| U0301 | `?T` used where `T` is required |
| U0302 | `try[E]` where `E` is not a throwable class testable at run time |
| U0303 | `?` where the error type is not a subtype of the function's |
| U0401 | Two stubs disagree about a place, or a stub disagrees with a Java annotation without `override` ([ADR 0008](../decisions/0008-stubs.md)) |
| U0402 | A stub does not match the Java code (no such class, member, descriptor or type path, or a contract on a primitive); also a Java member the compiler refuses (for example a raw type) |
| U0403 | Syntax error in a stub file |
| U0501 | Two files map to the same file class, or a declared type uses a reserved name |
