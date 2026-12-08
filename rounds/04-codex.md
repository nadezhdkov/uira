I can concede success coercion and plain-string interpolation, with precise rules. I would keep module boundaries tied to build artifacts and require explicit disambiguation when type arguments and indexing both make sense.

### 1. Success coercion

Accept **one-level success injection into a known expected `Result[T, E]`**, at return, tail, and argument positions. First try ordinary assignability; only then try wrapping. Do not infer a `Result` merely because wrapping could make an expression fit, and do not recursively wrap.

```text
fn find() -> Result[Reply, IOException] {
    Reply.Missing // injected as Result.Ok(Reply.Missing)
}
```

Your nested-result exception needs correction: a result-valued expression does **not** necessarily already match the expected type. Require explicit constructors whenever the success payload is itself a `Result`; a lint is insufficient to establish semantics.

`T -> ?T` remains ordinary nullable widening. `fail(e)` can construct the error variant using the expected success type. Document success injection as a coercion that constructs a different value—not as unchanged expression meaning.

### 2. Interpolation

Concede plain `"hello {name}"`, provided raw strings have both single-line and multiline forms. Define `"""..."""` as multiline interpolated text and `r"""..."""` as multiline literal text.

```text
@Route("GET", r"/orders/{id}")
let query = r"""SELECT payload FROM orders WHERE id = ?"""
```

That resolves literal braces. Specify raw quote delimiters and multiline indentation before freezing the string grammar.

### 3. Explicit type arguments

Semantic disambiguation is workable, but capitalisation conventions cannot resolve collisions between separate namespaces:

```text
f[T](x) // T could name both a type and an index value
```

Keep a neutral bracket-application node, preserving possible type syntax until checking. Resolve uniquely valid interpretations; reject ambiguous ones without a precedence preference. Permit parentheses to force the value interpretation, `f[(T)](x)`, and retain an explicit type-application escape for actual collisions. Its spelling can remain open.

### 4. Visibility

Exactly two modifier words is fine; the default needs no keyword. But **module = compilation artifact**, not package folder: moving a file between packages should not silently change who can access it.

| Declaration | Default | Explicit control |
|---|---|---|
| Top-level declaration | Module-internal | `pub`; `private` means file-local |
| Record component | Public, read-only | No visibility override in v1 |
| Class field | Private to declaring class | `pub` |
| Concrete method / interface requirement | Module-internal / public | Concrete methods allow `pub` or `private` |

Visibility is capped by the containing type. Constructors follow concrete-method rules.

### 5. Tuples

Agreed: defer tuple types, expressions, and tuple destructuring. Multiple results use records.

### Names

These are meaningful candidates, **not availability-cleared names**:

| Name | CLI | Extension | Meaning |
|---|---|---|---|
| Sabiá | `sabia` | `.sab` | Brazilian bird; the unaccented spelling keeps tooling simple. |
| Tico | `tico` | `.tico` | From *tico-tico*, suggesting a small, familiar bird. |
| Garça | `garca` | `.gar` | Heron: a recognisable bird name with a restrained feel. |
| Prumo | `prumo` | `.pru` | Plumb line: correctness and alignment. |
| Claro | `claro` | `.clr` | Clear: readable code and explicit contracts. |
| Rumo | `rumo` | `.rum` | Direction: a small language with a focused purpose. |

### Proposed milestones

- **M0 — Interop experiment:** compare implementation approaches; acceptance: Java→language→Java fixture covering signatures, nullness, callbacks, exceptions, and generics; choose compiler language.
- **M1 — Executable core:** acceptance: CLI compiles multi-file programs with control flow, records, sums, classes, and checked arithmetic, passing positive and negative tests.
- **M2 — Boundary guarantees:** acceptance: adversarial Java fixtures cannot introduce null as `T`, including through mutable aliases, arrays, callbacks, and generic reads.
- **M3 — Backend integration:** acceptance: a Gradle-built HTTP service uses a published Java framework, database library, annotations, and typed recovery; Java tests consume its API.
- **M4 — v1 readiness:** acceptance: published compiler/plugin artifacts reproduce that service from a clean checkout; specification and conformance suite agree.

### v1 non-goals

Persistent collections by default; tuples; extensions; reified generics; macros; user overloads; implicit error conversion; checked exception effects; automatic exception wrapping; deep immutability; race-freedom guarantees; concurrency keywords; native/JS targets; a package manager; universal framework compatibility; and transparent compatibility with arbitrary Java reflection or bytecode generation.