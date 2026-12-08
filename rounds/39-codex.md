**Uira has a real identity, but its roadmap currently makes that identity harder to see than its Java compatibility.** Removing colons will not fix that. Building a small service that feels consistently Uira—from data modeling through failure handling to deployment—will.

Its distinctive core should be:

> **A small, expression-oriented language for JVM services, where absence is explicit, recoverable failures are values, and foreign code cannot silently invalidate non-null types.**

That is a coherent combination, not an unprecedented invention. The danger is spending years perfecting foreign-member resolution before making ordinary application code pleasant.

A likely reaction from other communities—not a survey:

| User | What attracts them | What they will miss or question |
|---|---|---|
| Kotlin | Stronger enforcement at Java boundaries, explicit recoverable failures | “Why leave mature tooling, lambdas, generics and library ergonomics?” Kotlin explicitly acknowledges Java nullness escape routes. [Documentation](https://kotlinlang.org/docs/null-safety.html) |
| Scala | A deliberately smaller expression/data-modeling language | Generic ADTs and substantial pattern matching are baseline expectations, not optional polish. [Scala ADTs](https://docs.scala-lang.org/scala3/reference/enums/adts.html) |
| Gleam | Familiar values-first failure handling with JVM libraries | Whether Java exceptions and mutable aliases undermine the simple model. [Gleam Results](https://tour.gleam.run/data-types/results/) |
| Swift | Familiar optionals, enums, records and expressive calls | Fluent APIs, closures, inference and tooling |
| Rust | Explicit failures, exhaustive matching, predictable arithmetic | No ownership guarantees; boundary checking must not be advertised as general memory or alias safety |

| Position | Benefit | Cost | Verdict |
|---|---|---|---|
| **A. Safe-boundary language** | Sharp technical promise; easy to explain to Java teams | Foreign integration dominates development and examples | Necessary foundation, insufficient product identity |
| **B. Independent modern language on the JVM** | Freedom to build a coherent native experience | Pressure for another collections ecosystem, advanced types and runtime abstractions | Too broad for the current team and v1 |
| **C. Small service language with a strict Java boundary** | Native records/enums/results/functions for application logic; Java supplies infrastructure | Requires disciplined separation of core ergonomics from interop completeness | **Recommend** |

Choose C. Let Java provide databases, HTTP clients and observability. Let Uira determine how developers describe domain data and control flow.

The menu below is **proposed syntax, not a claim about current implementation**. ★ marks features that materially shape programming beyond shorter Java syntax; it does not mean Java cannot implement them. Examples are deliberately tiny.

| Feature | Priority | Three-line Uira-style sketch | JVM/compiler cost |
|---|---|---|---|
| **Nested/guarded patterns; record destructuring ★** | **Must v1**; or-patterns/range patterns v1.1 | `match reply {`<br>`  Found(Order(id, _)) if id > 0 => id`<br>`  _ => 0 }` | Ordinary tests/accessors at runtime; exhaustiveness and useful diagnostics are substantial compiler work. Guards do not establish exhaustiveness. |
| **Tuples + local destructuring ★** | **v1.1** | `let point = (10, 20)`<br>`let (x, y) = point`<br>`println("{x}, {y}")` | Tuple classes, possible allocation/boxing; adds type, inference and pattern rules. Records suffice for v1. |
| **Pipelines / chaining** | Chain with lambdas in **v1**; `|>` **skip v1** | `let names = users`<br>`  .filter { u -> u.active }`<br>`  .map { u -> u.name }` | Calls and closures; intermediate collections depend on library APIs. Do not promise fusion. |
| **Extension functions** | **v1.1**, tightly scoped | `extension fn String.slug() -> String {`<br>`  return normalize(this)`<br>`}` | Static-method lowering is cheap; imports, collisions and discoverability are not. |
| **Result propagation ★** | **Must v1** | `fn load(raw String) -> !Order {`<br>`  let id = parseId(raw)?`<br>`  return fetch(id) }` | Branches and early returns; consistent error typing matters more than punctuation. Keep `!T`’s error model explicit. |
| **Generic sum types ★** | **Must v1** | `enum Lookup[T] {`<br>`  Found(value T)`<br>`  Missing }` | Erased classes and payloads; possible boxing. Generic checking is real work, but no reification required. |
| **Structured concurrency; virtual-thread ergonomics ★** | Library in **v1**; concurrency syntax **skip** | `Scopes.run { scope ->`<br>`  let task = scope.fork { -> fetchOrder() }`<br>`  task.join() }` | Small syntax footprint; cancellation, joining, deadlines and failure aggregation require serious library design. No `async` keyword needed for blocking virtual-thread services. |
| **Persistent collections ★** | **Later** | `let old = Vec.of("a", "b")`<br>`let next = old.updated(0, "x")`<br>`println(old.get(0))` | Structural sharing, allocation and another collection model. Preserve read-only defaults now; do not call them immutable. |
| **Record copy-update ★** | **v1.1** | `let revised = order with {`<br>`  customer = "Ana"`<br>`}` | Constructor call; shallow copy. Cheap implementation, valuable ergonomics, no deep-copy implication. |
| **String interpolation** | **Must v1**, already designed | `let id = order.id`<br>`let text = "Order {id}"`<br>`println(text)` | Straightforward concatenation lowering. Defer custom template processors and DSL hooks. |
| **Lambdas + trailing blocks ★** | **Must v1, next priority** | `let labels = orders.map { order ->`<br>`  let id = order.id`<br>`  "Order {id}" }` | Closures/SAM adapters; captures may allocate. Define capture and return semantics precisely. |
| **Local/bidirectional inference** | **Must v1** | `fn total(xs [Int]) -> Int {`<br>`  let start = 0`<br>`  return xs.fold(start) { a, b -> a + b } }` | Compiler complexity, little direct runtime cost. Require API signatures; avoid whole-program inference. |
| **Optional chaining** | **v1.1** | `let customer = order?.customer`<br>`let label = customer?.name`<br>`println(label ?? "Guest")` | Null tests and temporaries; specify evaluation once and flattened nullability. |
| **Destructuring parameters** | **Later** | `fn label(Order(id, customer)) -> String {`<br>`  return "{id}: {customer}"`<br>`}` | Cheap lowering; more signature grammar. Local destructuring is easier to read and diagnose. |
| **`defer`** | **Later**; resource scopes in v1 | `let file = open(path)?`<br>`defer { file.close() }`<br>`return read(file)` | `try/finally` lowering, but return paths and competing failures need precise rules. Do not add alongside several equivalent cleanup constructs. |
| **Refinement types ★** | **Later**; validated records now | `type Port = Int where value >= 1 && value <= 65535`<br>`let port = Port.parse(raw)?`<br>`listen(port)` | Runtime validation is manageable; static proofs and preservation through Java/operations are hard. |
| **Units of measure ★** | **Later** | `let distance = Meters(100)`<br>`let elapsed = Seconds(5)`<br>`let speed = distance / elapsed` | Wrappers now; erased unit algebra later requires significant type-system rules. |
| **Compile-time evaluation ★** | **Later** | `const table = comptime {`<br>`  buildLookupTable(256)`<br>`}` | Interpreter/evaluator, reproducibility, resource limits and staging semantics. Not cheap constant folding. |
| **Built-in testing** | **Must v1 tooling** | `@test`<br>`fn parsesId() {`<br>`  assertEqual(parseId("42"), Ok(42)) }` | Annotation and runner; good failure rendering matters. No new keyword required. |
| **Canonical formatter** | **Must v1 tooling** | `let id    = 42`<br>`let name  = "Ana"`<br>`let ready = true` | No runtime cost; substantial polish. Alignment is formatter policy, never semantics. |
| **Scripting** | **Must v1 tooling** | `// uira run hello.uira`<br>`fn main() {`<br>`  println("Hello") }` | Compile/cache/run launcher. Keep normal modules and `main`; no second scripting language. |
| **Diagnostics as a feature** | **Must v1** | `let name = findName(id)`<br>`// name is ?String; greet requires String`<br>`greet(name)` | Continuous engineering investment. Show the mismatch, provenance and one useful remedy. |

**Do not reverse the v1 non-goals wholesale.** Keep tuples and extensions outside v1, but explicitly schedule them for v1.1 evaluation. If extensions arrive, make them imported, statically resolved, unable to override real members or access private state. Keep macros, user overloads, reified generics, persistent collections and concurrency keywords out. Generic ADTs are not reified generics and should move forward now.

For simplicity, adopt these rules:

- One obvious spelling per operation; no parallel collection-literal, pipeline and builder dialects.
- Infer locals and lambda parameters; write public parameter and result types.
- Use keywords to establish context, not to eliminate every punctuation mark.
- Make copying, mutation, failure propagation and foreign-boundary checks explainable.
- Prefer ordinary functions/libraries until syntax demonstrably removes repeated conceptual work.
- **Budget:** at most roughly **35 reserved words**, a **25-page core language guide**, and a separate interop guide. Treat overruns as design reviews, not automatic rejection. Few keywords alone do not make a language simple.

**Change the roadmap’s center of gravity.** Finish M2’s sound array/varargs baseline, then prioritize lambdas, generic functions/ADTs and nested matching. In M3, build three complete service examples—HTTP validation, database transactions, concurrent outbound calls—alongside formatter, test runner, launcher and diagnostics. Move copy-update and optional chaining ahead of exotic Java compatibility; leave tuples/extensions for v1.1.

Postpone comprehensive support for obscure synthetic signatures, deeply nested wildcard/owner types and unusual annotation propagation. **Never postpone a known soundness hole in an accepted construct:** reject unsupported boundaries clearly until implemented.

The success criterion should be: **a newcomer can write and understand a useful service in Uira without thinking in Java classes—and can still call Java when needed.**