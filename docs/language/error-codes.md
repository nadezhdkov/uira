# Error codes

**Status: the M0 prototype compiler produces U0101 to U0105, U0201 to U0204, U0206, U0207, U0208, U0210, U0211, U0212, U0214, U0215, U0216, U0217, U0219, U0218, U0220, U0221, U0222, U0223, U0224, U0225, U0226, U0227, U0228, U0229, U0230, U0231, U0232, U0233, U0234, U0235, U0236, U0237, U0238, U0239, U0240, U0301 to U0309, U0501 to U0503 and U0901; the checker proper comes with M1.** Every error has a code, a span and, when possible, a `help` line. Codes are
never reused. The compiler never crashes on bad input: a feature it does not support yet is an error that names the milestone.

| Range | Area |
| ----- | ---- |
| `U01xx` | Syntax: lexer and parser |
| `U02xx` | Names, types and checking |
| `U03xx` | Nullness, results and errors |
| `U04xx` | Java interop: classpath, stubs, boundary |
| `U05xx` | Files, packages, modules and visibility |
| `U09xx` | Not supported yet (names the milestone) |

The codes below are produced by the M0 prototype compiler (`prototype/`); the rest are reserved from the design. U0401 to U0404 are retired (ADR 0021): the compiler reads no Java class and no stub, and the codes are not reused:

| Code | Meaning |
| ---- | ------- |
| U0301 | `?T` used where `T` is required |
| U0302 | `Result[T, E]` where `E` is not an `Error` (a JDK exception is not one) |
| U0303 | `?` where the error type is not a subtype of the function's |
| U0401 | **Retired** (ADR 0021): it reported stubs, Java annotations or Java classes, which the compiler no longer reads |
| U0402 | **Retired** (ADR 0021): it reported stubs, Java annotations or Java classes, which the compiler no longer reads |
| U0403 | **Retired** (ADR 0021): it reported stubs, Java annotations or Java classes, which the compiler no longer reads |
| U0101 | Unexpected character or token (parser) |
| U0102 | A bad literal: unknown escape, unterminated string, integer that does not fit `Int` |
| U0103 | Syntax of the previous grammar (`fn`, `let`, `match`, `=>`, `pub`, `this`; `init` follows with the primary constructor): the `help` line writes the new form ([ADR 0022](../decisions/0022-minimal-syntax-grammar.md)) |
| U0104 | A declaration where only statements go: a function declared inside a body |
| U0105 | A visibility section (`public:`) (`open` on a field, or on an interface method) |
| U0201 | Unknown name, function or type |
| U0202 | Type mismatch |
| U0203 | A Java class has no such method (or no overload for these argument types), or no such public field; a static field read from an object, or an instance field from the class |
| U0204 | Wrong number of arguments, or an ambiguous overload (no Java overload is more specific than all the others, [ADR 0017](../decisions/0017-java-overload-resolution.md)) |
| U0205 | (unused: merged into U0207; codes are never reused) |
| U0206 | Name already defined in this scope |
| U0207 | Two declarations of the same name in one package, in one file or two |
| U0208 | An import names nothing: no function or type of the program. A Java class cannot be imported (ADR 0021) |
| U0210 | A function can end without returning its value |
| U0211 | Unreachable code |
| U0212 | A `match` does not cover every variant of its enum and has no `_` arm |
| U0214 | Assignment to something that is not a `var` (a `let`, a parameter or a `for` variable, or a final Java field) |
| U0215 | A variable can be read before it is assigned on some path |
| U0216 | A record construction has the wrong number of components |
| U0217 | `break` or `continue` outside a loop |
| U0218 | A class extends a class that is not `open` (reserved for M1) |
| U0304 | A member is read from a `?T` (it can be null) |
| U0305 | Comparing a `T` with `null`: it can never be null |
| U0306 | A `Result` value is dropped (a statement that is a call returning a `Result`) |
| U0307 | `?` on something that is not a `Result`, or in a function that does not return one |
| U0308 | `fail` outside a `return`, in a function that does not return a `Result`, or with an argument the error type does not admit; `fail("text")` where the error type is not `Error` itself |
| U0309 | retired: it belonged to `try[E]`, removed on 2026-12-16 |
| U0404 | **Retired** (ADR 0021): it reported stubs, Java annotations or Java classes, which the compiler no longer reads |
| U0240 | A class or a record names a type after `:` that is not a Uira class or interface (a record or an enum): a class extends Uira classes and implements Uira interfaces only (ADR 0021). A Java class is U0208 (import) or U0201 (unknown name) |
| U0239 | retired: it belonged to annotations, removed on 2026-12-16 (ADR 0021); `@Name` is U0103 |
| U0238 | retired: it belonged to annotations, removed on 2026-12-16 (ADR 0021); `@Name` is U0103 |
| U0237 | retired: it belonged to annotations, removed on 2026-12-16 (ADR 0021); `@Name` is U0103 |
| U0236 | retired: it belonged to annotations, removed on 2026-12-16 (ADR 0021); `@Name` is U0103 |
| U0235 | retired: it belonged to annotations, removed on 2026-12-16 (ADR 0021); `@Name` is U0103 |
| U0234 | retired: it belonged to annotations, removed on 2026-12-16 (ADR 0021); `@Name` is U0103 |
| U0233 | An interface is built like a class (`I()`) |
| U0232 | A class does not implement a method of an interface it names |
| U0231 | A class names a class after the first position of its supertypes (only interfaces may follow) |
| U0230 | A class extends itself, directly or through others |
| U0229 | An `override` has another signature than the method it overrides |
| U0228 | A private field or method used outside its class |
| U0227 | A method overrides a Uira method that is not `open` (ADR 0022) |
| U0226 | `override` with nothing to override |
| U0225 | A method overrides a superclass method without `override` |
| U0224 | `super(...)` misplaced, with nothing to call, or with arguments no superclass `init` takes |
| U0223 | `this` used, or a method called, in an `init` before every field is assigned |
| U0222 | A field is not assigned by a constructor and has no initial value |
| U0218 | A class extends a final class, a record, an enum or an interface used as a class |
| U0221 | An enum has no variants |
| U0220 | A record component has a name Java reserves (`toString`, `hashCode`, ...) |
| U0219 | `main` has parameters or a return type (the prototype takes none), or is called |
| U0999 | Internal compiler error: the IR verifier found an invalid IR (a bug in `uirac`, never a mistake in the program) |
| U0901 | Not supported yet (the message names the milestone); a lambda is U0901 until the language has function types (M3) |
| U0503 | A file name cannot become a Java class name (`x.y.uira`, a leading digit) |
| U0502 | A `private` function is imported or called from another file |
| U0501 | Two files map to the same file class, a file class or record class already exists (on the classpath or as a file class of the program), or a declared type uses a reserved name |
