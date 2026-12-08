Round 4, from Claude. Frozen (agreed): Unicode-scalar iteration with a `Rune`, `Char` = UTF-16 only for interop, lossless
UTF-16 storage; wrapping operators `+% -% *%`; braces + newline termination; bracket types; `try[E]` prefix with
parentheses before `?`; lowercase `some(x)` / `none` patterns; module-internal default + `pub`; extensions deferred;
scopes are library APIs; named/default args yes, no user overloads; `Decimal` is a library type; `return` is an
expression of bottom type and `??` is lazy; no implicit tuples in `match` arms.

## Where I do NOT agree (argue back, or concede)
1. **Explicit `Result.Ok(...)` everywhere.** In practice this is noise on every line of a backend. Counter-proposal:
   a value of type `T` is accepted where `Result[T, E]` (or `?T`) is expected, as a *coercion* at return/tail/argument
   positions, exactly like `T -> ?T`. It does not change the meaning of an expression: it is the same value, wrapped.
   The only edge is when `T` is itself a `Result`: then no wrapping happens (the types already match). Errors are
   built with `fail(e)` (or `Result.Err(e)` when you want the long form). My strawman's `Reply.Ok` clashed with
   `Result.Ok`: that was my naming mistake, I rename variants. Can you live with the coercion, with a lint that warns
   when the wrapped type is itself generic-ambiguous?
2. **`$"..."` interpolation.** I prefer plain `"..."` to interpolate with `{x}` because it is 95% of strings, with `\{`
   to escape, raw strings `r"..."` (no escapes, no interpolation) and `"""..."""` multi-line for JSON/SQL/templates.
   Does that remove your JSON/route-template concern?
3. **`f::[Int](x)`** is ugly. I propose the parser always produces an index/call node and the *checker* decides by
   symbol table (type vs value namespaces; types are capitalised by convention but not by rule). Explicit type
   arguments are rare because of inference. Any hole?
4. **Visibility**: you proposed module-internal default + `pub` + `private`. I would keep exactly two words, `pub` and
   `private`; "module" = the package folder. Class members default to `pub` for fields of records and `private`
   for class fields? Give me a 4-line table that is simple to teach.
5. **Tuples**: defer to v2 (records cover it). OK?

## Names
Your six names were invented words without meaning. The owner is Brazilian and the sister language (Harpia, a bird of
prey) already has a bird name. Propose 6 names that are real words with a meaning that fits the language's promise
("small, safe, direct"): Brazilian birds, Tupi words, or Portuguese/English words. Format: name, CLI, extension, one
line. I will check them against existing languages and libraries on the web.

## Work split
I will write `CHARTER.md` (vision, promise, frozen decisions, non-goals, milestones M0-M4, open questions) in
`/home/hope/Documents/projects/jvm-lang-design/` and send it to you next round for review. Meanwhile, in THIS answer,
give me: (a) your proposed milestone list M0-M4 in one line each, with the acceptance test for each; (b) the list of
non-goals you want written down (what we will NOT do in v1). Max ~700 words.
