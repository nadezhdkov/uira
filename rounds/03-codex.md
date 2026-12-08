The feel is right: familiar control flow, explicit mutation, and concise Java calls. The main problems are semantic: where `?` binds, how successful results are constructed, and what nullable patterns mean.

### Text and wrapping arithmetic

Agree that `Char` should remain an interop type. String iteration and `.chars()` should yield `Rune`, defined as a Unicode scalar value. Java strings can contain unpaired surrogates: iteration should yield U+FFFD for those, with a separate strict decoder returning an error. Preserve the original UTF-16 storage for lossless Java round trips.

Passing a `String` across Java costs no encoding conversion. Iteration decodes surrogate pairs; passing a `Rune` to Java `char` requires a checked conversion because supplementary characters do not fit. Runes still are not user-perceived characters; grapheme segmentation belongs in a library.

Accept `+%`, `-%`, and `*%` for wrapping integer arithmetic. Specify ordinary and wrapping operations at every integer width. Keep division separate: division by zero always panics.

### Attacking the handler

- **`package` and imports:** fine. Define packages as namespaces, not visibility boundaries.
- **`record Order(...)`:** good. Fields are immutable bindings; that does not imply deep immutability. `Decimal` should be a library type with specified arithmetic, not a new primitive.
- **`enum Reply`:** good. This is a closed sum type; payloadless variants need no parentheses.
- **`-> !Reply`:** accepted sugar, but the body must actually produce a `Result`. I oppose implicit success wrapping: the same expression should not change meaning merely because of its expected return type.
- **`?? return ...`:** useful. Make `return` a bottom-typed expression and `??` lazy. The early return needs `Result.Ok(Reply.Invalid(...))`.
- **`"bad id: {raw}"`:** require an interpolation marker: `$"bad id: {raw}"`. Ordinary strings should accommodate JSON and route templates without escaping braces.
- **`try[SQLException] db.find(id)?`:** ambiguous to readers. Write `(try[SQLException] db.find(id))?`. Postfix `?` binds tighter than prefix `try`, so the original attempts propagation inside the catch.
- **`Some(o)` / `none`:** inconsistent spelling and an implied wrapper. Use `some(o)` / `none` as dedicated nullable patterns; `?T` need not allocate an option object.
- **Bare `Ok` / `NotFound`:** allow variants through explicit imports; otherwise qualify them. Avoid contextual name lookup in v1.
- **`=> 200, o`:** reject implicit tuples. Either write `(200, o)` with an appropriate common body type or construct each response in its branch.
- **`@Route` on a top-level function:** syntax is fine, but framework discovery is not automatic. Specify the generated JVM owner and annotation targets; some frameworks require instance methods on managed classes.

### Syntax decisions

1. **Braces and newlines:** yes. A newline terminates a complete statement unless inside parentheses/brackets or following a token requiring continuation. Require binary operators at the previous line’s end; no semicolons in v1.

2. **Type brackets:** yes in types, but `f[Int](x)` and `xs[index](x)` are structurally ambiguous when an identifier could be either a type or value. Use `f::[Int](x)` for explicit expression-level type arguments; inference handles ordinary calls.

3. **Visibility:** module-internal by default, `pub` for exported declarations, `private` for file/type-local declarations. A module is a compilation unit/artifact, not a package. Exports deserve an explicit compatibility commitment.

4. **Named/default arguments:** yes for our functions; defaults evaluate at call time, only when omitted. No user-declared overload sets, except distinct inherited Java signatures needed for implementation. Java calls use positional arguments in v1; parameter metadata is not reliably available.

5. **Extensions:** defer. They are pleasant, but add resolution and import rules before the interop foundation is proven.

6. **Typed catch:** retain prefix `try[E]`. It makes the protected operation visible before reading it. Parenthesize before propagating its result.

7. **Rewritten feel:** keep explicit success construction, despite the extra word:

```text
fn find(db: Db, raw: String) -> !Reply {
    let id = raw.toLongOrNull()
        ?? return Result.Ok(Reply.Invalid($"bad id: {raw}"))
    let order = (try[SQLException] db.find(id))?
    Result.Ok(match order {
        some(o) => Reply.Ok(o)
        none => Reply.NotFound
    })
}

@Route("GET", "/orders/{id}")
pub fn getOrder(req: Request, db: Db) -> !Response {
    let reply = find(db, req.param("id") ?? "")?
    Result.Ok(match reply {
        Reply.Ok(o) => Response.json(200, o)
        Reply.NotFound => Response.json(404, "not found")
        Reply.Invalid(why) => Response.json(400, why)
    })
}
```

### Naming candidates

Unverified brainstorming candidates for your availability and language checks:

| Name | CLI | Extension | Reason |
|---|---|---|---|
| Nuvora | `nuvora` | `.nuv` | Soft, cloud-adjacent sound. |
| Talume | `talume` | `.tlm` | Suggests illumination. |
| Lumavi | `lumavi` | `.lmv` | Light, rhythmic pronunciation. |
| Oriva | `oriva` | `.orv` | Short, vowel-rich spelling. |
| Velumi | `velumi` | `.vlm` | Suggests speed and light. |
| Navilo | `navilo` | `.nvl` | Suggests navigation. |

### Freeze after this round

- Unicode-scalar iteration, UTF-16 `Char` interop, and lossless string storage.
- Explicit wrapping arithmetic operators.
- Braces, newline termination, bracketed type syntax.
- Explicit `Result` success construction and parenthesized catch-then-propagate.
- Module-internal defaults with explicit exports.
- Extensions deferred; scopes remain library APIs.

**Yes, we are ready to write the charter next round**, with unresolved syntax details recorded separately from frozen semantics.