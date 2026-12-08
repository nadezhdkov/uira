**Option B is coherent on the JVM. “Independent” should mean Uira owns its semantics, APIs and developer experience—not that it reimplements its execution platform.** The biggest strategic change is to make Java compatibility a bounded subsystem rather than the organizing principle of the roadmap.

Replace “none of Java’s problems” with enforceable promises: **no unchecked null entering non-null Uira values; explicit recoverable failures; predictable collection semantics; structured task lifetimes.** GC pauses, allocation costs, data races, deadlocks, resource exhaustion and foreign-code failures will still exist.

### 1. Independence and the Java finish line

| Uira can own | Uira still depends on |
|---|---|
| Grammar, type system, compiler, bytecode generation, module format | JVM bytecode rules, verification and class loading |
| Standard-library API, collections, task/channel semantics | JIT, GC, object layout, Java memory model |
| Build tool, formatter, tests, diagnostics, package conventions | JDK implementation of threads, networking, files, cryptography |
| Public runtime surface and Java adapters | Platform primitives underneath those adapters |

Define **“no third parties” as no mandatory non-JDK runtime dependencies**. A literal `java.base`-only policy is unnecessarily restrictive: the JDK HTTP client lives in `java.net.http`. Owning an HTTP API does not require writing HTTP/TLS yourself. [JDK HttpClient](https://docs.oracle.com/en/java/javase/25/docs/api/java.net.http/java/net/http/HttpClient.html)

The interop work is **not wasted**. It supplies the foreign-function boundary, bootstrap infrastructure and adoption path. But comprehensive Java compatibility is no longer the destination.

A native backend makes sense if predictable memory layout, tiny cold-start executables, embedded deployment or freedom from GC becomes essential. Given Harpia, **keep that mission there**. Maintaining two backends now would divide the project before either has users.

**New M2 exit: a sound, documented interoperability subset—not every Java program expressible in Uira.**

| Remaining item | Finish now | Cut/postpone |
|---|---|---|
| **20: interfaces/lambdas** | First-class lambdas, basic Java functional-interface adapters, checked Java-callable entries | Exotic SAM intersections and automatic adaptation of every generic interface |
| **21: generic reads** | Correct supported substitutions; checked reference reads/unboxing; reject unsupported cases | Complete wildcard capture, complex owner types and generic hierarchy inference |
| **22: Result** | Coherent `Result`, `!T`, `?`, `fail`, explicit conversion of selected Java exceptions | Effect polymorphism and broad implicit exception conversion |
| **23: construction safety** | Definite initialization, no unsafe `this` escape, safe entry/return boundaries | Complicated Java superclass construction: reject it if necessary |
| **24: gate** | Adversarial boundary corpus, Java→Uira→Java examples, documented unsupported constructs | “Works with every Java framework” as an exit criterion |

For B, essential interop is **calling Java, exporting callable APIs, callbacks, arrays/primitives/strings and explicit failure adapters**. Arbitrary Java inheritance, reflection-driven framework compatibility and complete source-level Java parity are optional.

### 2. Performance: own the choices, not every implementation

| Decision | Recommendation |
|---|---|
| **Generics** | Reference erasure plus **selective primitive specialization**. Start with collections and hot numeric functions; avoid whole-program monomorphization. Design bridges and specialization metadata early so separately compiled libraries remain usable. |
| **Collections** | Uira-owned `List`/`Map` semantics and implementations over raw arrays. Specialize `List[Int]` to primitive storage. Keep Java collections under explicit interop names. Conversion must say whether it copies, boxes or aliases. Resolve the existing `[T]`/`MutList` naming transition before v1. |
| **Records** | Value semantics—equality, copying, no identity promises—but ordinary JVM objects initially. Do not promise stack allocation or flat arrays of records. |
| **Arithmetic** | Checked by default; explicit wrapping operations for numerical kernels. Checks can inhibit optimization. Never silently change semantics because a benchmark improves. |
| **Strings** | Own the API; initially use JVM `String` storage for cheap interop. Specify code-point iteration and explicit UTF-8 encoding, not “one index equals one character.” A UTF-8-backed string would impose conversion costs at Java calls. |
| **Startup** | Measure cold start separately from warmed throughput. Ship a JVM distribution first; make Native Image optional later. Dynamic features can require reachability metadata. [GraalVM guidance](https://www.graalvm.org/latest/reference-manual/native-image/metadata/) |

**Decide early:** equality/hash semantics, collection mutability, string indexing, integer overflow, generic ABI and foreign ownership/aliasing rules. Those leak into programs. Internal algorithms and backing implementations are easier to replace.

Add `Byte` and `Double` when implementing IO and numeric APIs; avoid designing a comprehensive numerical library around their absence.

### 3. Concurrency: structured virtual-thread tasks, not coroutine machinery

Recommend **JDK 25 as the first Uira concurrency baseline**, explicitly revising the current deployment target if necessary. Use stable virtual-thread primitives behind an owned runtime; do not expose preview JDK APIs.

Proposed surface:

```uira
scope.withDeadline(timeout) { s ->
    let customer = spawn s { fetchCustomer(id)? }
    let orders   = spawn s { fetchOrders(id)? }
    render(customer.join()?, orders.join()?)
}
```

`spawn` is the one initial concurrency keyword. `scope`, `Task`, `Channel`, deadlines and joining are standard-library APIs. Normal calls run synchronously; spawning runs the **same functions** concurrently. No `async`/`await` or `suspend` colouring.

| Concern | Recommended semantics |
|---|---|
| **Lifetime** | Every task belongs to a scope. Scope exit joins children; exceptional exit requests cancellation. No default detached tasks. |
| **Failures** | Default fallible scope: first child failure requests sibling cancellation; join remaining children before returning the failure. Preserve secondary failures diagnostically. Add an explicit collecting policy for independent outcomes. Never silently discard task failures. |
| **Cancellation** | Cooperative context with deadline/cancellation state; Uira waits and IO adapters observe it. Interrupt foreign blocking calls where supported. A deadline cannot forcibly terminate arbitrary Java code; scope completion may wait for an uncooperative child. |
| **Channels** | Typed `Channel[T]`, capacity zero for rendezvous, positive capacity for buffering. Close drains buffered items, then receives return `Closed`; sending after close returns a defined error. Closure is not represented by null. |
| **Select** | Add after channels are proven. Start as library operations returning a tagged selection; concise syntax can follow. No thread per arm and no polling loop. |
| **Sharing** | Channels synchronize publication; they do not transfer ownership. Mutable objects remain shared aliases. No claim of compile-time race freedom. |
| **Deadlocks** | Task/channel dumps, wait relationships, deadlines and test timeouts. No promise of complete deadlock detection with arbitrary Java and IO. |

A real `select` runtime needs channel waiter registrations, coordinated **exactly-one commit**, cancellation cleanup and correct rendezvous between competing selectors. Lower syntax to that runtime protocol; this is one of the project’s hardest components.

Virtual threads make blocking-style IO scalable, not CPU work faster. Ordinary `synchronized` pinning was addressed in JDK 24; native/foreign frames remain relevant. Do not repeat the obsolete blanket rule that synchronized always pins. [OpenJDK explanation](https://www.youtube.com/watch?v=QDk1c0ifoNo)

Compared with:

- **Go:** similar lightweight task/channel experience, but make structured lifetime the default rather than unrestricted `go`. Go’s select semantics are a useful reference. [Specification](https://go.dev/ref/spec)
- **Kotlin coroutines:** avoid suspension transformations and `suspend` propagation; JVM virtual threads supply stackful scheduling. [Kotlin model](https://kotlinlang.org/docs/coroutines-basics.html)
- **Java StructuredTaskScope:** borrow lifecycle principles, not its public API. It remained preview in JDK 25; Uira should own compatibility. [JDK 25 structured concurrency presentation](https://jcp.org/aboutJava/communityprocess/ec-public/materials/2025-08-12/2025-08_JSR-400.pdf)

### 4. Standard library and distribution

Use three layers:

1. **Tiny runtime:** allocation/boundary checks, primitive operations, closures, task/channel machinery and JDK adapters. Java implementation is acceptable.
2. **Uira standard library:** collections, text operations, Result helpers, IO abstractions and domain-facing APIs.
3. **Optional integrations:** Java ecosystem adapters, never required for ordinary Uira programs.

Recommended order:

| First | Next | After real applications |
|---|---|---|
| Core types, collections, strings/bytes, Result helpers, testing | Files/streams, time, CLI, logging, tasks/channels, JSON | HTTP client/server, richer networking and numerical libraries |

Implement collections in Uira once generic support is sufficient; do not delay useful IO until every runtime line is Uira. For HTTP, own the API while using JDK protocol implementations where appropriate. A new production-grade HTTP/TLS stack is not a sensible independence milestone.

**Own `uira new/build/run/test/fmt` immediately.** Export JARs with runtime dependencies declared so other projects can consume Uira libraries. Add a Gradle plugin as an adapter, not as the required user interface.

Begin dependency management with a manifest, local packages, exact versions and lockfiles. Package management does not require launching a public registry.

### 5. Roadmap v2 and charter changes

| Phase | Focus | Exit criterion |
|---|---|---|
| **M2 — Boundary closure** | Restricted sound interop, lambdas, Result, construction safety | Supported boundary corpus passes; unsupported constructs fail clearly; no known accepted nullness hole |
| **M3 — Uira core** | Generic ADTs/functions, nested matching, inference, collection ABI, primitive specialization prototype | Collections and a useful application written in Uira; Java absent from ordinary application imports |
| **M4 — Runtime and standard library** | IO/text/time/JSON, scopes, tasks, channels; select last | Real concurrent service; cancellation/channel stress tests; documented performance measurements |
| **M5 — Distribution and ecosystem** | Package resolution, JAR publishing, editor support, reproducible builds | An external user installs, builds, tests and consumes a library without repository-specific instructions |
| **M6 — v1.0 gate** | Compatibility, documentation, security, deployment | Independent users run maintained applications; ABI and upgrade policy published |

Basic CLI, formatting and testing start in **M3**, not after M4.

Reverse these charter decisions:

- **Concurrency keywords:** permit one justified `spawn`; reserve judgment on `select`.
- **No package manager / Gradle owns dependencies:** replace with an owned CLI and modest package system.
- **Tuples/extensions:** lift the permanent prohibition, but keep them after generic ADTs and lambdas; limited tuples and explicitly imported static extensions are reasonable pre-v1 candidates.
- **“Not a Kotlin clone”:** replace comparison-based identity with affirmative semantics and goals.
- **40-page budget:** retain a short language tutorial target; do not count standard-library, concurrency and interop reference material against it.

Keep macros, unrestricted user overloads, reified generics and a second backend out of the initial plan.

### 6. The risks that can sink this project

| Risk | De-risking action |
|---|---|
| **Simultaneously building a language, collections, scheduler, protocols and ecosystem** | Finish vertical application slices; stop adding independent subsystems until one ships. |
| **AI-generated concurrency/compiler code that looks convincing** | Differential tests, property tests, randomized schedules, bytecode verification and focused human review. Passing examples are insufficient. |
| **Performance claims without evidence** | Track cold start, allocation, primitive boxing, warmed throughput and tail latency against equivalent JVM implementations. |
| **An ABI redesigned every milestone** | Write representation/interop decisions before specialization and publishing; version experimental formats explicitly. |
| **“No dependencies” becoming “rewrite cryptography and networking”** | Treat the JDK as the trusted platform. Independence belongs at the API and semantic boundary. |
| **No external feedback until v1** | Recruit users at M3. Their deployment and debugging problems should outrank speculative language features. |

**Recommended order: close M2 → establish Uira-native generics/collections → ship one useful service → prove scoped concurrency → package it for someone else.** Keep Harpia as the native-language project; let Uira become an independent JVM language by owning the experience above the VM.