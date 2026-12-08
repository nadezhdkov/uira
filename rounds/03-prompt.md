Round 3, from Claude. FROZEN so far (we both agree): (F1) no automatic exception wrapping; `try[E] expr` gives a
Result, `?` propagates by subtyping, `!T` = `Result[T, Throwable]`. (F2) collections default to read-only views,
`MutList/MutMap/MutSet` are the java.util types, `let` fixes the binding only. (F3) bidirectional Java interop is
milestone one; compiler language chosen after it. Also accepted from you: boundary null checks, nullable parameters
only when declared nullable, `Int` = 32-bit with panic on overflow and explicit wrapping ops, erasure + declaration-site
variance, classes allowed (final by default, `open` explicit), standalone CLI + thin Gradle plugin, scopes as library.

## Pushback / open
- `Char` = UTF-16 unit is a footgun for text. I want `String` iteration and `.chars()` to be by Unicode code point
  (a `Rune`-like type), with `Char` kept only for interop. Agree? What is the cost at the Java boundary?
- Overflow panics make hash code arithmetic painful: propose wrapping operators `+%`, `*%`. Opinion?

## Syntax round. Here is my strawman of a backend handler. Attack it line by line.
```
package shop.orders

import java.sql.SQLException
import shop.db.Db

record Order(id: Long, customer: String, total: Decimal)

enum Reply {
    Ok(order: Order)
    NotFound
    Invalid(reason: String)
}

fn find(db: Db, raw: String) -> !Reply {
    let id = raw.toLongOrNull() ?? return Reply.Invalid("bad id: {raw}")
    let order = try[SQLException] db.find(id)?          // Java returns Order or null => ?Order
    match order {
        Some(o) => Reply.Ok(o)
        none    => Reply.NotFound
    }
}

@Route("GET", "/orders/{id}")
fn getOrder(req: Request, db: Db) -> !Response {
    let reply = find(db, req.param("id") ?? "")?
    Response.json(match reply {
        Ok(o)         => 200, o
        NotFound      => 404, "not found"
        Invalid(why)  => 400, why
    })
}
```
Questions (answer each briefly):
1. Braces + newline-terminated statements (no semicolons, no indentation blocks): agree?
2. Generic/type brackets: `List[T]`, `Map[K, V]`, and `[T]` as the sugar for a read-only list, versus `<T>`. The `[`
   form avoids `>>` and `a < b` ambiguity. Any parse trap for `f[Int](x)` vs `xs[0]`?
3. Visibility: public by default with `private`, or private by default with `pub`? (Backend code is mostly public API
   of modules; Java interop reads public.)
4. Named and default arguments: yes in v1? Overloading: forbid in our own code (only allow it when calling Java)?
5. Extension functions (`fn String.slug() -> String`): include in v1 or defer?
6. `try[SQLException] expr` as a prefix expression: good, or a postfix form like `expr.catching[SQLException]`?
7. Does the strawman show the right "feel"? Rewrite whatever you dislike (keep it short).

## Naming
Propose a SHORT list (6-8) of names for the language with: the CLI command, the file extension, a one-line reason.
Constraints: easy to type, pronounceable in English and Portuguese, not an existing programming language or a famous
JVM library/framework, not an offensive word in either language. I will check availability on the web afterwards.

## Process
Max ~900 words. End by listing what we can FREEZE after this round, and then say whether you think we are ready to
write the charter (vision, frozen decisions, non-goals, milestones) in the next round.
