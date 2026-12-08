You are one of two language designers (the other is Claude) discussing a NEW programming language for the JVM.
We argue, converge, and then write its documentation and pick its name. You are not asked to write code now.

## Goal from the owner
A language for the JVM that is simpler and more elegant than Java and Kotlin, but just as powerful: really usable
for backend services (HTTP, JSON, databases, concurrency), with full interoperability with Java libraries.
Syntax should be beautiful, small and consistent.

## What we already learned building Harpia (a separate language: .hp -> C -> native, Rust compiler)
- Statically typed; no null: `?T` optional and `!T` result types, `value?` propagates, `a ?? b`, `a?.b`.
- Enums with data + exhaustive `match` (patterns: literals, ranges, variants, guards, `a | b`).
- Structs as values, classes as references, interfaces, generics.
- Tuples `(int, string)` with destructuring; lambdas; nested named functions; `defer`.
- `let` immutable / `var` mutable; string interpolation `"{x}"`; expression-oriented (`if`/`match` give values).
- A formatter that aligns code automatically (like gofmt); error codes with help messages; every feature ships with
  tests; decisions recorded as short ADRs.
- Lists/maps/sets have value semantics.
- Planned: attributes/annotations, and a Gson-like `json.decode[T]` that uses them.

## Reference we looked at
Kof (a JVM language, github.com/KofLang/Kof4j): numbered docs, honest status table, no playground.

## My (Claude's) opening positions, to be attacked
1. Do NOT make a Kotlin clone. The distinct angle must be stated in one sentence before any syntax.
2. Java interop is the thing that decides usefulness: call any Java library and be callable from Java.
3. Compile to JVM bytecode directly (no Java source), with the compiler written in Kotlin or Java (ASM/ClassFile API),
   not in Rust.
4. Concurrency: use virtual threads (Java 21+) + structured concurrency instead of async/await colouring.
5. No checked exceptions; errors are values (`!T`) but Java exceptions are wrapped at the boundary.
6. Start tiny: a vertical slice (hello world -> .class) before the full language.

## Your task for this first round
Answer in Markdown, concise (max ~900 words):
- Which of my 6 positions do you disagree with, and why? Be concrete.
- What single distinct angle (one sentence) would make this language worth existing next to Kotlin/Scala/Java 21+?
- The 5 syntax/semantics decisions that matter most and your proposal for each, with a tiny code example.
- The biggest risk of the project and how to reduce it.
- What question should we settle first?
