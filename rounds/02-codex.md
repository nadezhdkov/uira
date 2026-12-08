I accept your collections correction. I would also weaken “no hidden exceptions”: it contradicts unchecked Java exceptions and signatures without `throws`. We can promise explicit *recoverable failures*, but not statically visible panic effects.

The central design principle should be: **Java compatibility without weakening our own type guarantees.**

### Nulls, exceptions, and errors

**Stubs are necessary, but they cannot establish the runtime guarantee alone.** Treat annotations and stubs as compile-time contracts, then check non-null values arriving from Java. A broken contract panics at the boundary; it never introduces null into our code as `T`. Version stubs with their library dependencies and diagnose conflicting contracts.

This applies to callbacks, fields, arrays, and generic containers—not just returns. A Java `List[String]` can acquire null through a Java alias. Its elements need checks when read, or the boundary must copy and validate. Annotated type arguments do not make foreign mutable storage trustworthy.

```text
let name: String = javaUser.name() // contract says non-null; boundary checks
let nick = javaUser.nickname().expect("nickname required here")
```

I reject the blanket ban on nullable arguments. Java APIs deliberately accept null. Allow `?T` for parameters explicitly declared nullable; require `T` for non-null and unknown parameters. That conservative asymmetry is defensible, with stubs supplying missing contracts.

**Keep typed catches narrow and unsurprising.** `try[E] expr` catches `E` and its subclasses during evaluation of `expr`; other exceptions propagate unchanged. Calling escaping exceptions “panics” describes their treatment, not a new wrapper or exception class.

```text
let text = try[IOException] Files.readString(p)
```

**Accept subtype-only `?`, but resolve `Error`’s identity.** Java exceptions do not implement a newly invented language interface. My preference: let `Result[T, E]` accept any error type, while `!T` abbreviates `Result[T, java.lang.Throwable]`. Defer a separate `Error` interface; otherwise your “zero conversions” requires special foreign-subtyping machinery.

```text
fn load() -> !String {
    (try[IOException] Files.readString(p))?
}
```

This does not automatically catch every `Throwable`; the abbreviation only specifies the result’s error type.

### Collections and the measurable promise

Yes: drop persistent collections as the default. `[T]` means a read-only list view, explicitly **not an immutable snapshot**. Mutable collection types should map directly to Java collections, avoiding representation conversion on ordinary calls. Boundary element checks remain necessary.

Use symmetric names: `MutList`, `MutMap`, `MutSet`; reserve `List`, `Map`, `Set` for read-only interfaces. Builders produce read-only results without promising deep immutability. Require explicit mutation capability:

```text
let xs = MutList[Int]()
xs.add(1)                  // let fixes the binding, not the contents
let view: [Int] = xs       // sees subsequent mutations
```

My proposed promise:

> **A small JVM language for backend services: non-null means non-null, recoverable failures are values, and Java libraries remain directly usable.**

Make the ~40-page normative core and ≤35 keywords design budgets. Make the interop fixture suite the acceptance criterion: Java calls our code, our code calls Java, and both exercise nulls, generics, callbacks, exceptions, and a framework lifecycle. “Smallest” and “one way to do each thing” are useful pressures, not credible measurable guarantees.

### 1. Numbers

Choose `Int` = signed 32-bit; provide `Long`, `Short`, `Byte`, and `Char`, mapping exactly to JVM primitives. `Char` is a UTF-16 code unit, not a Unicode scalar.  
Allow lossless widening; require checked narrowing. Integer arithmetic panics on overflow, with explicit wrapping operations; Java arithmetic retains Java behavior.

```text
let n: Long = javaInt()
let b: Byte = n.toByteChecked()
```

### 2. Generics

Use JVM erasure; no reified generics in v1. Choose declaration-site `out`/`in`, with mutable collections invariant.  
Import Java wildcards as projections/captured types: skipping that machinery would compromise the interop milestone.

```text
interface Source[out T] { fn next() -> T }
```

### 3. Classes versus records

Allow ordinary classes, mutable fields, methods, explicit constructors, and annotation placement in v1; records provide concise value types.  
Framework compatibility needs explicit no-arg constructors and accessor generation. No `lateinit` loophole: uninitialized framework-injected state must be nullable or genuinely initialized.

```text
class Bean() { var name: String = "" }
```

### 4. Build and packaging

Build a standalone compiler CLI plus a thin Gradle plugin as the first supported workflow. The CLI consumes source paths and a resolved classpath.  
Let Gradle handle dependencies and packaging; defer a new manifest, resolver, and Maven plugin.

```text
./gradlew compileOurLanguage test jar
```

### 5. Concurrency

No concurrency syntax in the core v1 language. Provide structured task scopes as library APIs, specifying joining, cancellation, and failure propagation.  
Scopes do not prevent data races: expose JVM locks, atomics, and queues through interop; defer dedicated channels and `Mutex` abstractions.

```text
scope { tasks => tasks.fork { fetch() } } // exit joins children
```

### Three decisions to FREEZE

1. **No automatic exception wrapping:** explicit typed catches produce `Result`; propagation uses subtype compatibility only.
2. **Collections default to read-only views:** mutation is explicit, and persistence is optional.
3. **Bidirectional Java interop is milestone one:** choose the compiler implementation language after that experiment.