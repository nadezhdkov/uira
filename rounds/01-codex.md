## Where I disagree

**1 — Agree, with a condition.** “Not Kotlin” is a constraint, not an identity. Our distinction must remove everyday complexity, rather than assemble different spellings for familiar features.

**2 — Agree, but define “full interoperability.”** Calling Java and being callable from Java are essential. Making every language feature look native to Java is a different, expensive promise. We should guarantee predictable mappings and explicit adapters, not identical ergonomics in both directions.

**3 — Agree on direct bytecode; disagree on ruling out Rust.** Compiler implementation language is an engineering choice, not language design. Kotlin is my initial preference for proximity to Java tooling, but existing compiler expertise could outweigh that. Choose after a small interop experiment, not by principle.

**4 — Agree on virtual threads; qualify structured concurrency.** Make synchronous-looking blocking code the default. But define our own small task-scope contract instead of baking a particular Java concurrency API into syntax. We must specify cancellation, child failure, and scope exit before adding `spawn`.

**5 — Disagree with automatic exception wrapping.** A compiler cannot reliably distinguish an expected Java failure from a programming defect. Wrapping every exception into `!T` would quietly turn bugs into ordinary outcomes. Expected failures should become values through explicit adapters; unexpected exceptions should retain their identity and stack traces. No checked-exception declarations in our language does not mean no exceptions can escape.

**6 — Agree, but hello world is too weak a milestone.** Follow it immediately with a bidirectional Java test: call an overloaded Java method, implement a Java interface, handle a nullable return, and call our compiled API from Java. That tests the actual proposition.

## The distinct angle

**A JVM language with a small, explicit semantic core: non-null application types, typed recoverable failures, and scoped concurrency, with Java’s mismatches visible at the boundary.**

That is a hypothesis worth testing—not yet proof that we deserve to exist.

## The five decisions that matter most

### 1. Nullability and Java boundaries

Use `?T`, immutable `let`, mutable `var`, and local type inference. No implicit nullable-to-non-null conversion.

Unannotated Java reference returns should conservatively become optional. Recognized nullability annotations may refine their types; trusted non-null foreign returns should be checked at entry.

```text
let name: ?string = javaUser.getName()
let label = name ?? "anonymous"
```

This introduces friction deliberately. Reduce it through reusable, typed library adapters, not a hidden “platform type” that can undermine non-null guarantees.

### 2. Errors must have identifiable types

Bare `!T` conceals a major decision: **what is the error type?** I propose `Result[T, E]` as the semantic foundation. Postpone shorthand until its meaning is settled.

`?` propagates a result only when its error fits the enclosing return type. Initially, provide no implicit error conversions.

```text
fn load(id: int) -> Result[User, LoadError] {
    let row = database.find(id)?
    Ok(User(row.name))
}
```

Java adapters catch named exception types and map them explicitly. Ordinary foreign calls retain exception behavior; the compiler does not manufacture result types.

### 3. Data modeling before inheritance

Prioritize immutable records, data-bearing enums, exhaustive `match`, and interfaces. Omit user-defined implementation inheritance initially, while supporting the Java inheritance relationships needed for interop.

```text
enum Lookup {
    Found(User)
    Missing
}

let label = match lookup {
    Found(user) => user.name
    Missing => "unknown"
}
```

A record can have structural equality while using an ordinary JVM object representation. Do not promise flattened storage or Harpia-style value semantics merely because we call something a “struct.”

### 4. Mutation and collection ownership

Separate binding immutability from object immutability. Make language-native collections persistent values; make Java-backed mutable collections explicit. Never imply that passing a collection into Java preserves value semantics automatically.

```text
let names = ["Ada", "Lin"]
let expanded = names.append("Sam")  // names remains unchanged
let foreign = expanded.toJavaMutableList()
```

This is a stronger distinction than syntax. It also has costs: allocation, conversion, equality rules, and API design need measurement.

### 5. Concurrency needs lifetime rules

Use ordinary functions for blocking operations. Provide a library-level task scope first, with children unable to outlive it.

```text
scope { tasks =>
    let user = tasks.fork { fetchUser(id) }
    let orders = tasks.fork { fetchOrders(id) }
    Dashboard(user.join(), orders.join())
}
```

Specify that child failure requests sibling cancellation, scope exit waits for children, and cancellation is cooperative. Do not promise instantaneous cancellation or hide the possibility that a blocking foreign operation delays exit.

## Biggest risk

**We accidentally build a cleaner-looking Kotlin with a much smaller ecosystem and a much larger interop tax.**

Reduce that risk with one representative backend workflow using existing Java libraries: HTTP request → JSON → database → concurrent downstream calls. Design its public Java-facing API too. Record every cast, adapter, annotation, and surprising failure. Let that evidence constrain the language before expanding its feature list.

## What should we settle first?

**When Java’s semantics conflict with ours, which guarantees must survive, and what explicit friction will we accept to preserve them?**

Start with one concrete case: an unannotated Java method that may return null and throw exceptions. Its treatment will determine whether our proposed identity is real.