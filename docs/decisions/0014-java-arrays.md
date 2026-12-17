# 0014: Java arrays: `Array[T]`

Status: **proposed** (M2 PR 19, 2026-12-08). Not yet seen by the owner; the names `Array`, `get`, `set` and `size` are provisional.
The corpus cases `null_array_element` already wrote `xs.size()` and `xs.get(i)`; this ADR keeps them.
**Superseded by [ADR 0021](0021-leave-java-interop.md)** (accepted 2026-12-17). Kept as the record of what was learned.

## Decision

1. **A Java array is `Array[T]`**, a new type that is the JVM array itself (no wrapper, no copy): a `String[]` returned by Java is an
   `Array[String]`, an `int[]` an `Array[Int]`, a `String[][]` an `Array[Array[String]]`. `[T]` stays the read-only list.
2. **Operations**: `xs.size()`, `xs.get(i)`, `xs.set(i, v)` and `for x in xs`. There is no `xs[i]` (ADR for brackets is still open, see the
   M1 matrix). An index out of range is Java's `ArrayIndexOutOfBoundsException`, a panic in `main`, as for lists.
3. **Every read of a non-null element is checked.** Java can store null in any array at any time, so `get` and `for` read the element and
   check it (`Boundary.nonNull`, "broken contract at an array element") before it becomes a `T`. The IR verifier enforces it: an
   `ArrayGet` whose result is a non-null reference must be `checked`, and a primitive element never is.
4. **Element nullness.** `Array[?T]` can be written as well as inferred. By default the elements of an array are `T` (ADR 0008 defaults). A contract on the path `[]` (`return[] nullable`
   in a stub, or `@Nullable String[]` as a type annotation in the class file) makes them `?T`: `Array[?String]`, read without a check.
   A nested array is an element like any other: a null inner array is stopped when it is read.
5. **Primitive and boxed arrays.** `int[]`, `long[]` and `boolean[]` are `Array[Int]`, `Array[Long]` and `Array[Bool]`. `Integer[]`, `Long[]`
   and `Boolean[]` are read as Ints, Longs and Bools too, and a null element panics before it is unboxed; they print as `Array[Integer]`,
   `Array[Long]` and `Array[Boolean]`, different types from `Array[Int]` and the others (a program can name only the primitive form).
   The elements of a Java generic array (`List<String>[]`) keep the raw element type: the signature is not followed inside an array. `byte[]`, `char[]`, `short[]`, `float[]` and `double[]` are not
   expressible yet: a Java member that mentions one does not exist for the prototype (U0203).
6. **Varargs.** A Java `T...` method also takes its arguments one by one: they are packed into a new array, and the array is never null
   (a call that packs cannot pass Java's `f((String[]) null)`). Packing is tried only when no overload takes the arguments as written. The elements follow
   the same rules as any argument: `Int` widens to `long...`, an `Int` is boxed for `Integer...`, an `Int`, `Long` or `Bool` for `Object...`.
   The array a call packs is never null; a parameter that a contract makes nullable can still receive `null` by passing an array argument directly.
7. **Arrays are invariant.** `Array[String]` is not an `Array[Object]`, and `Array[?String]` is not an `Array[String]`. An array may be
   passed where Java takes `Object`.

## Not decided here

- **Creating arrays** from Uira (`Array[Int](n)`, a literal). A new `String[n]` has null elements, which an `Array[String]` must not have,
  so a reference array needs a fill value or a literal; this waits for the owner's taste. For now arrays come from Java and go to Java.
- `xs[i]` and slicing; `Array[?Int]`; variance (`Array[out T]`); `byte[]` and `char[]` (needs `Byte` and `Char` types).
- `fn main(args Array[String])`.

## Consequences

- No conversion at the boundary: a Java array and an `Array[T]` are the same object, so Java can still change it while Uira reads it;
  checking each read, not each array, is what keeps `T` honest (the same reason as for `MutList`).
- Reading a primitive element costs one `iaload`; a reference element adds one null check.
