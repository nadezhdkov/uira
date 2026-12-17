# 0013: Declaration syntax: `name Type`, `->` results, `:` for supertypes

Status: **accepted** by the owner on 2026-12-08; the declaration syntax is **replaced by [ADR 0022](0022-minimal-syntax-grammar.md)** (accepted 2026-12-17; the name-then-type rule stays). Input: round 34 with Codex (`rounds/34-*`) and a file of side-by-side
examples the owner compared (styles A to D: `name: Type`, `name Type`, `Type name`, and a hybrid).

## Decision

1. **A declared name is followed directly by its type, with no `:`**, everywhere a name is declared: parameters, record
   components, enum variant components, class fields, `let` and `var`.

   ```uira
   record Order(id Long, customer String, total Decimal)

   enum Lookup {
       Found  (order Order)
       Missing
       Invalid(reason String)
   }

   fn find(db Db, raw String) -> !Lookup { ... }

   let limit Int = 10
   var total Long          // assigned later; definite assignment applies
   let name = "ana"        // the type is inferred
   ```

   The colon of earlier versions is **U0101** with a help line that writes the declaration without it (`write `x Int``), so
   old code gets one clear message.
2. **The result type stays after `->`**: `fn area() -> Int`. The owner finds it easier to read than a bare type after the
   parameters.
3. **`:` now means only "is a subtype of"**: `class Dog : Animal, Named`. There are no `extends` or `implements` keywords:
   fewer reserved words to learn.
4. **The constructor stays `init(...)`**; an instance is still created with no keyword (`Dog()`).
5. **Layout is the formatter's job and never changes meaning.** When `uira fmt` exists (see the roadmap), it writes:
   - one blank line between the members of a class: the fields as one group, then each `init`, then each method;
   - aligned columns in groups of consecutive lines: the `=` of `let`/`var`, the `=>` of `match` arms, the `(` of enum
     variants with components, and the types of components written one per line.

   ```uira
   open class Shape {
       pub let name String

       init(name String) { this.name = name }

       fn area() -> Int { return 0 }
   }

   class Square : Shape {
       pub let side Int

       init(side Int) {
           super("square")
           this.side = side
       }

       override fn area() -> Int { return side * side }
   }
   ```

## Why it parses

After the name of a declaration the parser always expects a type, so `?String`, `!T`, `[Int]` and `MutMap[K, V]` need no
separator (a qualified type such as `java.lang.String` is not accepted in a declaration yet: import the class). In `let` and `var`, an `=` right after the name means the type is inferred; anything
else on the same line is a type. The keywords (`let`, `var`, `fn`, `record`, `enum`, `class`), the commas and the `=`
before a value keep every boundary explicit. A declaration's type must be on the same line as its name.

## Costs

- A forgotten `=` (`let a Int`) is reported where the `=` was expected, not as a missing `:`.
- `name: value` remains free for named arguments **in calls**, a different context, if they are ever added.
- A future lambda needs its own introducer (for example `fn(x Int) => x + 1`); this decision does not choose it.

## Not changed

Earlier ADRs keep the spelling of their time (`name: Type`) in their examples; this ADR supersedes it. `docs/02-tour.md`,
the corpus, the tests and the fixtures were rewritten mechanically.
