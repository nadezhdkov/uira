# 0002: JVM target and emitted ABI

Status: proposed, **provisional until the M0 fixtures pass**. This is task 1 of M0: it fixes what the first fixtures
assume, so they can fail against something precise. Anything here may change when a fixture shows it is wrong; the
change then comes with the fixture that showed it.

## Context

Java must be able to call Uira code and Uira must call Java (decision F3). Both directions need an agreed shape of the
class files: names, descriptors, generic signatures, where nullness and visibility live, and what a `Result` looks
like from Java.

## Decision

### Target
- Class files for **Java 21** (major version 65), emitted directly as bytecode with stack map frames, no Java source.
  A newer target is a compiler flag, not a language change.
- A small runtime jar, `uira-runtime`, is the only library the emitted code depends on: `Result`, `Panic`,
  `Boundary` checks, nullness marker annotations, helpers for `Rune` and checked arithmetic. It has no other
  dependency.

### Names
- A file `orders.uira` in package `shop` is the class `shop.OrdersFile` (file name in UpperCamel + `File`), final,
  with `pub` top-level functions as `public static` methods and module-internal ones public with the internal marker.
  Two files that map to the same class name, or a declared type with that name, are a compile error.
- A package is the JVM package. The module (the build artifact) is not visible in names.
- A `private` top-level function is a `private static` method of the file class; a `private` type is
  package-private with the marker. (The compiler, not the JVM, keeps other files of the package from naming it.)

### Primitive and basic types

| Uira | JVM descriptor | In generics (erased) |
|---|---|---|
| `Int` | `I` | `java.lang.Integer` |
| `Long` | `J` | `java.lang.Long` |
| `Short` / `Byte` | `S` / `B` | `Short` / `Byte` |
| `Float` / `Double` | `F` / `D` | `Float` / `Double` |
| `Bool` | `Z` | `Boolean` |
| `Char` | `C` | `Character` |
| `Rune` | `I` (a code point) with the `@Rune` marker | `Integer` |
| `String` | `Ljava/lang/String;` | same |
| `Unit` | `V` as a return type; `uira.rt.Unit` as a type argument | `uira.rt.Unit` |
| `Decimal` | `Ljava/math/BigDecimal;` | same |

### Nullness in the emitted code
- A reference type `T` is emitted as the plain class with a `@uira.rt.NonNull` type annotation; `?T` is the same class
  with `@uira.rt.Nullable`. Both are `RUNTIME`-visible type annotations, so Java tools and other compilers can read
  them. A `?Int` is `Ljava/lang/Integer;` with `@Nullable`; an `Int` never boxes unless it is a type argument.
- The emitted code itself never stores null in a `T`; a public entry point that receives a `T` from Java
  checks it (`Boundary.nonNull`) before using it, since Java callers can pass null.
- Other compilations read a `@uira.rt.Meta` class annotation (format versioned, content to be fixed in task 4) for what
  descriptors cannot say: module-internal visibility, `Rune`, and variance of Uira-declared types.

### Records and enums
- `record Order(id: Long, customer: String)` is a real **Java record** (a final class extending `java.lang.Record`
  with the `Record` attribute), accessors named like the components (`long id()`), a canonical constructor that
  rejects null for non-null components, component-wise `equals` and `hashCode`, and a generated `toString` that
  guards against cycles.
- `enum Lookup { Found(order: Order)  Missing }` is a **sealed abstract class** `Lookup` with the
  `PermittedSubclasses` attribute and one **final nested class** per variant (`Lookup$Found`, with the same shape as a
  record; `Lookup$Missing`, with a single `INSTANCE`). Java 21 `switch` pattern matching works on it.
- A class is a final class unless declared `open`; fields are private, accessors are generated only if declared.

### `Result`
- `uira.rt.Result<T, E extends Throwable>` is a **sealed abstract class** with final subclasses `Result.Ok<T, E>`
  (`T value()`) and `Result.Err<T, E>` (`E error()`), plus `isOk()`. Nothing else: no methods that throw, no adapter.
- `-> !T` is `Result<T, Throwable>`; `Result[T, E]` keeps `E` in the generic signature.
- `try[E] expr` is an exception table entry: the handler catches `E` (subclasses included), puts the original
  throwable, with its stack trace, in `Err`, and rethrows nothing. Any other exception leaves the method unchanged.
- `?` is a branch on `Err` that returns the same `Err` (re-typed), which is a subtype check at compile time.
- A function returning `Unit` that can fail is `Result<Unit, E>`.

### Panics and the boundary
- `uira.rt.Panic extends RuntimeException`; `Boundary.nonNull(value, where)` throws `BoundaryViolation extends Panic` with
  the name of the Java member whose contract was broken. Overflow and index errors are `Panic` too.
- No emitted method declares `throws`. Checked Java exceptions pass through untouched (the JVM does not check them).

### Generics and wildcards
- Erasure, with the `Signature` attribute always emitted so Java sees `List<Order>`.
- Java `? extends T` is imported as `out T` and `? super T` as `in T`; an unbounded `?` as `out Any?`. A Java method that
  returns `List<? extends Number>` is therefore `List[out Number]` (read-only for us); the elements are checked on read.
- Declaration-site variance on Uira types is emitted as the matching wildcard at every use in a signature (use-site
  variance is what Java sees).

### Annotations
- `@Name(args)` is emitted with its own retention. Targets: an annotation on a record component goes to the component,
  the field, the accessor and the constructor parameter as Java's record rules allow; `@field:`, `@getter:`, `@param:`
  choose one. On a top-level function the target is the static method. A class-target annotation on a file needs
  an explicit file-owner target (`@file:Name`).

## Out of scope for this decision
Overload selection of Java methods with boxed arguments (ADR 0005), what a Java caller sees for a function with
default or named arguments (to be decided with the fixtures; the first fixtures use none), the stub file format (M0
task 3), the contents of `@Meta` (M0 task 4).

## Consequences
- A Java developer reads Uira's output as ordinary Java: records, sealed classes, a `Result` class, annotations.
- The runtime jar is a small compatibility surface that must be versioned with the compiler.
- Every row above is covered by a fixture in task 2, so a wrong row shows up as a failing test, not a surprise in M3.

## Open questions
1. Is a nested class per enum variant the right name scheme when two enums in one file have the same variant name?
   (Nested names avoid the clash; confirm in the fixture.)
2. `@NonNull`/`@Nullable` of our own versus JSpecify: ours avoids a dependency; a later compatibility switch is likely.
3. `Unit` as a type argument: a real singleton class, or `Object`/`Void`.
