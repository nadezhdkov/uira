# 2. A tour in one service

The syntax below is the current proposal, not a working program.

```uira
package shop

import java.sql.SQLException
import shop.db.Db

record Order(id: Long, customer: String, total: Decimal)

enum Lookup {
    Found(order: Order)
    Missing
    Invalid(reason: String)
}

fn find(db: Db, raw: String) -> !Lookup {
    let id = raw.toLongOrNull() ?? return Lookup.Invalid("bad id: {raw}")
    let order = (try[SQLException] db.find(id))?      // Java returns Order or null, so db.find gives ?Order
    match order {
        some(o) => Lookup.Found(o)                    // the enclosing tail match receives success injection
        none    => Lookup.Missing
    }
}

@Route("GET", r"/orders/{id}")
pub fn getOrder(req: Request, db: Db) -> !Response {
    let lookup = find(db, req.param("id") ?? "")?
    match lookup {
        Lookup.Found(o)       => Response.json(200, o)
        Lookup.Missing        => Response.json(404, "not found")
        Lookup.Invalid(why)   => Response.json(400, why)
    }
}
```

- `let` binds once; `var` can change. A newline ends a complete statement, except inside parentheses or brackets or
  after a continuation token; there are no semicolons.
- `{raw}` inside a string interpolates; `r"..."` is raw, so route templates keep their braces.
- `?` returns early with the error; `??` falls back, and its right side runs only if needed.
- `try[SQLException] expr` catches that class and its subclasses and gives a `Result`; other exceptions propagate
  unchanged.
- `db.find` is assumed to return a nullable `Order` (a Java fixture or stub says so). `Route`, `Request` and `Response`
  are placeholders for a web framework's types. `@Route` alone does not make the static method discoverable: the
  framework needs an adapter, or the handler lives in a class. Success injection is provisional (ADR 0003).
- A `match` over an enum must cover every variant.
