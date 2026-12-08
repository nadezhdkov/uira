**The colon is not required.** Uira can use `name Type` with straightforward recursive descent, provided declaration keywords, commas, `=`, and statement boundaries remain explicit.

| Option | Parsing and ambiguity | Beginner diagnostics | Alignment |
|---|---|---|---|
| **A — `name: Type`** | Clear transition into type grammar. Supports all listed type forms. Future lambdas still need their own delimiters. | Best error recovery: “expected `:`” or “expected a type.” | Good: names, types and `=` can form columns. |
| **B — `name Type`** | Straightforward in parameters/components and after `let`/`var`: after the name, `=` means inference; otherwise parse a type. `?T`, `!T`, `[T]`, qualified names and nested generics are unambiguous **in that declaration context**. | Slightly weaker: `let a b` means “declare `a` with type `b`,” potentially hiding a missing `=` until later. Report “expected `=` after type `b`.” | Best fit for the owner’s preference: name-first columns without punctuation. |
| **C — `Type name`** | Straightforward inside known declaration contexts. Keep `let`/`var` if avoiding speculative parsing: bare declarations and expressions can share prefixes such as `Name[T]`. Inference needs a separate form, e.g. `let x = expr`. | Familiar to Java users; long types delay the name. Without declaration keywords, mistakes can be misread as expressions. | Types align first; long generic types push names far right. |
| **D — hybrid** | Equally parseable when each context has one fixed rule. Keeping `:` for locals preserves A’s inference/type boundary. | Adds a rule to remember: “why does this declaration need a colon but that one doesn’t?” | Fine mechanically, less visually consistent. |

The important boundaries are independent of colons:

- **`x [1]` is an expression-context issue**, not an ambiguity in `let x [T] = expr`. Don’t distinguish indexing from generic calls by spaces. Uira’s current `Name[T]()` parser already uses capitalization and speculative parsing; removing declaration colons neither creates nor solves that.
- Keep commas between parameters/components and `=` before defaults. Put declaration annotations before the binding (`@A x String`); define a separate position if type-use annotations are added.
- Give future lambdas an explicit introducer, such as `fn(x String) => expr`. Named arguments can still use `name: expr` in calls—call arguments and declarations are different contexts.
- Respect statement boundaries: a missing initializer must not make the parser consume the next line as a type.

**Recommendation: B**, consistently, retaining `let`/`var`, `fn`, `init`, and `override fn`. Use explicit inheritance keywords for readability:

```uira
record Order(id Long, customer String)

fn find(db Db, raw String) -> !Lookup { ... }

class Dog extends Animal implements Named {
    pub var energy Int

    init(energy Int) { ... }
    override fn speak() { ... }
}
```

`init` is already an unambiguous constructor marker; `constructor` adds length without improving parsing.

Make alignment entirely the formatter’s job: align adjacent bindings’ `=` and enum payload parentheses in small groups. Spaces and column widths must never affect meaning; retain the language’s existing newline rules.