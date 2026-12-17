# 0022: The grammar of the minimal syntax

Status: **accepted** (owner, 2026-12-17). Every choice below was answered by the owner on 2026-12-16 or is taken from the owner's
[Minimal Syntax proposal](../proposals/minimal-syntax.md). It was the contract for the parser migration (ADR 0021, plan step 3), which is done: see "As implemented" below for what the prototype reads and what it still differs in.
The accepted and rejected programs are in [`tests/syntax/`](../../tests/syntax/README.md) and were written **before** the parser changed.
It replaces the declaration syntax of [ADR 0013](0013-declaration-syntax.md) (`fn`, `let`, `match`, `=>`, `pub`, `init`, `this`) and the visibility
spelling of [ADR 0004](0004-visibility.md); the error model is [ADR 0023](0023-errors-as-values.md).

## Decision

### 1. Words

- **Reserved (25):** `class record enum interface var` `public private open override` `if else when for while in break continue`
  `return true false none self` `package import` `spawn`. `spawn` is reserved for the concurrency ADR (M4) and does nothing yet.
- **Not reserved**, ordinary names in the prelude: `println`, `Result`, `Ok`, `Err`, `some`, `Error`. `try`, `fn`, `let`, `match`, `init`, `this`, `pub`
  are no longer words: they are ordinary identifiers, so old code fails with a clear message (section 8).
- Naming: PascalCase for types, camelCase for functions, methods and bindings. Capitalisation never decides access.
- Layout, comments, literals and strings (`"{x}"`, `r"..."`, `"""..."""`) are unchanged from the prototype lexer. There are no semicolons: a newline ends a complete
  statement unless it is inside parentheses or brackets or after a token that needs a continuation (a binary operator goes at the end of the line, CHARTER section 3). `:=`, `=` and `->` count as such tokens.

### 2. Bindings

```
binding   = name ":=" expr                      // immutable, type inferred
          | name type "=" expr                  // immutable, type written
          | "var" name "=" expr                 // mutable, type inferred
          | "var" name type [ "=" expr ]        // mutable, type written; without "=" it is assigned later (definite assignment)
assign    = target ( "=" | "+=" | "-=" | "*=" | "/=" | "%=" ) expr
```

- `x := 1` declares; `x = 2` assigns to an existing `var`. Assigning to an immutable binding or a parameter is **U0214** (as today).
- A name already visible in the function, outer scopes included, is **U0206**: no shadowing (the prototype's rule, tests `for_var_shadow`, `match_binder_shadow`).
- Immutability is of the binding, not deep.
- **Whitespace separates a binding's type from its name when the type starts with `?`, `!` or `[`:** `user ?User = f()` is a binding; `f()?` (postfix `?`,
  no space before it) propagates; `xs[i]` (no space before `[`) is an index. The formatter writes this form, so it is never a choice.

### 3. Functions and methods

```
function  = [ visibility ] [ "open" | "override" ] name [ typeParams ] "(" [ param { "," param } ] ")" [ "->" type ] body
body      = block | "=" expr
param     = name type
```

- No keyword. In a declaration context (file level, class, record, enum, interface body) `name(` is always a declaration; in a body it is always a call. There is
  **no ambiguity** because a function is declared only in a declaration context. A declaration inside a body (a local function) is **U0104**.
- **Without `->` a function returns `Unit`** (owner, 2026-12-16). A block body ends in `return` only where `-> T` is written; a body `= expr` without `->` needs an
  `expr` of type `Unit` (otherwise **U0202**, help: write `-> T`). There is no inference of a return type, so a signature never depends on its body.
- `= expr` is one expression (it may span lines); several statements use `{ ... }`. Interfaces declare `name(params) [-> T]` with no body, or with one for a default.
- `main()` takes no parameters and returns `Unit`. Generics keep brackets: `first[T](xs [T]) -> ?T`. Lambdas are **not specified here**: the current form stays until their own ADR.

### 4. Visibility (owner, 2026-12-16)

- `public` and `private` are written **on each declaration**. There are **no sections** (`public:` is **U0105**).
- **Without a modifier, a function, method, class, record, enum or interface is `public`.** Fields and the parameters of a primary constructor are `private` unless
  `public` is written. Record components stay public and read-only; interface requirements are public.
- `private` at file level means "this file"; `private` in a type means "this type". The module-internal default of [ADR 0004](0004-visibility.md) is dropped (superseded).
  A private function called from another file is **U0502** (as today).

### 5. Types

```
class     = [ vis ] [ "open" ] "class" Name [ typeParams ] [ "(" ctorParam { "," ctorParam } ")" ] [ ":" supertype { "," supertype } ] [ "{" member* "}" ]
ctorParam = [ vis ] [ "var" ] name type [ "=" expr ]
supertype = Name [ "(" args ")" ]                      // the superclass call, if any, is first
member    = [ vis ] [ "open" | "override" ] ( function | field )
field     = binding                                    // `n Int = 0`, `n := 0`, `var n = 0`, `var n Int`
record    = [ vis ] "record" Name [ typeParams ] "(" comp { "," comp } ")" [ ":" Name { "," Name } ] [ "{" member* "}" ]
enum      = [ vis ] "enum" Name [ typeParams ] "{" ( variant | member ) { sep ( variant | member ) } "}"      // sep: a newline or ","
variant   = Name [ "(" comp { "," comp } ")" ]
interface = [ vis ] "interface" Name [ typeParams ] [ ":" Name { "," Name } ] "{" member* "}"
```

- **Only the primary constructor** (owner, 2026-12-16): the parameters in the class header. Other ways to make an object are ordinary functions. There is no `init`; ordering
  of initialisation and the escape of `self` get their own ADR when the need arrives. A class without `(...)` has no parameters.
- **Primary-constructor defaults** (owner, 2026-12-16): a trailing parameter with `= expr` may be omitted at the call (`Player("ana")`). Only constructors have defaults; no named arguments.
- Classes are final; `open` allows inheritance. `:` replaces `extends` and `implements`; at most one superclass (which must be `open`).
- **`override` is required to override a concrete `open` method of a superclass** and not to implement an interface requirement (owner, 2026-12-16). `self` is the receiver (owner, 2026-12-16).
- Records and enums keep structural equality and the JVM mapping of [ADR 0002](0002-jvm-target-and-abi.md).

### 6. Control flow and `when`

- `if c { } else { }` as a statement and as an expression; no parentheses. `for x in xs`, `while c`, `break`, `continue`, `return` unchanged.
- `when` replaces `match`; arms use `->`:

```
when subject { pattern -> expr  ...  }        // by value, enum case, Ok/Err, some/none
when         { condition -> expr ... }        // conditions, in order
```

  First applicable arm wins, no fall-through, `_` is the rest. A `when` that gives a value must be exhaustive; a `when` on an enum or a `Result` must cover every case even when its value
  is dropped (**U0212**). `?.` is **not** in this grammar (it was not in M1; it needs its own decision).

### 7. Results and nullness (ADR 0023)

- `!T` is `Result[T, Error]`; postfix `?` propagates; `fail(x)` is `return Err(x)`; a plain `T` becomes `Ok(x)` only at the `return` of a `!T` function.
- **`Ok`, `Err`, `some` and `none` need no prefix**, in expressions and in patterns (owner, 2026-12-16): `Ok(x)`, `Err(e)`, `when r { Ok(v) -> ... Err(e) -> ... }`.
  `Result.Ok` stays valid. This is the one exception to "variants are always qualified"; it is closed (these four names, no general contextual resolution).
- `?T`, `some(x)`, `none`, `??` are unchanged. `?T` never converts to `T` implicitly.

### 8. Old syntax gets one clear error

The prototype's syntax is not accepted. Instead of a generic parse error, each construct of the old grammar is **U0103** with a `help` line that writes the new form:
`fn`, `let`, `match`, `=>`, `pub`, `init`, `this`, `:` between a name and its type (the old colon is still **U0101**, ADR 0013). `try[E]` is already gone (an unknown name).

New codes (in [error-codes.md](../language/error-codes.md)): **U0103** old syntax, **U0104** a declaration where only statements go (a local function), **U0105** a visibility section or a modifier where it does not belong.

### 9. The formatter (`uira fmt`)

Not built here. Its rules are fixed by this ADR only where they affect parsing: four spaces per level, and the whitespace rule of section 2. Vertical alignment of related lines is later work.

## Consequences

- **The parser, the checker's handling of `this`/`pub`/`init`, the corpus, the tour and the examples are rewritten** in the migration PR (plan step 3). The Java boundary code is untouched until step 4.
- The fixtures in `tests/syntax/` are the acceptance contract: the parser PR makes them pass, and a change to a fixture is a change to this ADR. After the parser exists, the expected errors are checked against what it
  really reports and the diff is read.
- Costs: **whitespace decides `?T` and `[T]` after a binding name** (small, and the formatter owns it); no module-internal visibility; one exception to qualified variants.
- Not decided here and not started: lambdas, `init` and extra constructors, `?.`, named arguments, top-level constants, annotations (`@Test`), `scope`/`spawn`, string format specs (`{price:.2}`), the `uira fmt` layout.

## As implemented

**Parser PRs 1 and 2 (2026-12-16)**, the prototype now reads the grammar of sections 1 to 3, 6 and 8, with these interim differences, each removed by a later PR:

- **`when` takes an enum value, a `Result` or a `?T`**, or literals (`Int`, `Long`, `String`, `Bool`) when its subject is a name or a field of a name (a call is U0901: bind it first). `when { cond -> v ... _ -> v }` works too.
  Both literal forms are read as nested `if` expressions, and `_` is required (U0212). `Ok`/`Err`/`some`/`none` without a prefix are PR 3; the prototype still writes absence as `null` and `Result.Ok(x)`.
- **The old grammar gives U0103** for `fn`, `let`, `match`, `=>`, `pub` and `this`; a visibility section is U0105; a function declared in a body is U0104; `x: Int` is still U0101.
- **`self` is the receiver** (the checker still calls it `this` internally); `this` is U0103. `+=`, `-=`, `*=`, `/=` and `%=` are read as `x = x + v`.
- The reserved words are not usable as names: `none`, `self`, `class`... (a field named `class` became `Class` in one test). `Double` literals, `Long` record components and `?.` do not exist in the prototype, so the fixtures use `Int` and `Long` values.
- **Classes (PR 2).** The primary constructor works: parameters are fields (private unless `public`, `var` for mutable), a trailing parameter may have a default, `: Super(args)` is the superclass call, a class may have no body
  (`class Empty`). It is read as the `init` the checker already knows (one per shorter list of arguments), so `A(1)` and `A()` follow the old rules (U0216, U0224). A class with a primary constructor and an `init` is U0101.
  `open` goes on a method; overriding a Uira method that is not `open` is **U0227**; an interface requirement needs no `override` (U0225 is only for a superclass method). The old `iface_missing_override` test was
  removed for that reason. No modifier means public for everything (only `private` ever changed what the compiler does). In the corpus, every method of an `open class` was marked `open`, which keeps the old behaviour.
- **Errors (PR 3).** `Ok(x)`, `Err(e)` and `Ok()` are constructors of the library `Result`, in the prelude (no prefix) and in patterns (`Ok(v)`, `Err(e)`, `Ok`); `Result.Ok` still works. Their `Result` type comes from where they are written: a `return`
  (also through `if`, `when` and `??`), a binding with a type, an assignment, a field initializer; anywhere else (a bare `r := Ok(1)`, an argument) it is U0202 with a help line. `none` is `null` and `some(x)` is `x`: the prototype has no `?T` for a
  value of a primitive type, so `v := some(1)` is an `Int`, not a `?Int`. **Success injection is narrow (ADR 0023):** a plain `T` becomes `Ok(value)` only at the `return` of a function (and the tail `when` / expression body, which are returns);
  in a typed binding, an argument, a field or after `??` it is U0202, help `write Ok(...)`. A `Result` inside a `Result` is written `Ok(...)` too.
- **The own `Error` is done in the prototype** (ADR 0023, "As implemented"). A record can name interfaces after `:` and have a body of methods (below), so the fixture `ok/errors` passes.
- **A record has interfaces and methods (2026-12-17).** `record R(a Int) : I, J { m() -> T = ... }`: the names after `:` are Uira interfaces only (U0240 for a Java type), the body holds methods only (data is the header: a field in the body is U0901), there is no `open` (a record is final: U0105), and a method named like a component is U0207. In a method a component is read by its bare name or `self.name`. The checker treats the body as a class without fields (the "view" of `RecordSym`) and reuses the rules of classes for `override`, interface requirements (U0232) and signatures. A `[Rect]` is still not a `[Shape]` (no variance in lists).
- **`init` is U0103 (done after the removal of the first Java slice).** A class has only the primary constructor; `init(...)` and `super(...)` are gone, `: Super(args)` is the superclass call. The tests that only exercised the body of an `init`
  (a `let` field assigned on some paths, `self` escaping, `super` not first, `return` or `?` in an `init`, two `init`s) were deleted with it: there is no constructor body to check. What a field initializer or a header argument can do with
  `self` is still checked (U0223, `class_this_in_super`, `class_super_inherited_field`). Two diagnostics at one place and with one code are reported once (a primary-constructor parameter is also a field).
- The whole corpus (`tests/`, `prototype/tests/`, `fixtures/uira/`) was rewritten to this syntax line by line, so error line numbers did not change. `make syntax` runs the fixtures the parser passes
  (`tests/syntax/passing*.txt`): 9 of 10 programs and 18 of 18 rejections today.

## Plan

1. This PR: the ADR, the translated proposal, the fixtures and `make syntax` (checks that the fixtures are well formed; nothing is compiled).
2. Parser and checker migrated to this grammar, in several PRs, fixtures first: **PR 1 done** (syntax of functions, bindings, `when`, `self`; corpus rewritten); **PR 2 done** (primary constructor, defaults, `open` methods, public default, `when` on values; `init` stays until the Java boundary goes); **PR 3 done** (`Ok`/`Err` prelude, narrow injection; the own `Error` is not in it); then the removal of the Java boundary, then the own `Error`, then `init` as U0103.
3. The formatter, after the parser.
