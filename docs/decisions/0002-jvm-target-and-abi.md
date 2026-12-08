# 0002: JVM target and emitted ABI

Status: draft. To be completed before M0 starts.

## Decision so far
- Compile to JVM bytecode directly, no Java source. Minimum target: Java 21 (virtual threads), to be confirmed.
- Top-level functions of `orders.uira` in package `shop` become static methods of the public class `shop.OrdersFile`.
- A record is a final class with accessors and generated `equals`, `hashCode`, `toString` (cycle-safe).
- An enum with data is a sealed hierarchy: one abstract class and one final class per variant; a payloadless variant
  may be a singleton.
- `?T` of a reference type is the reference (null is `none`); `?Int` is `Integer`.

## TODO
Freeze before the fixture: classfile target, boxing and capture rules, accessor signatures, and what happens when two
files map to the same owner class name.
Primitive boxing in generics; wildcard capture; how Java calls a function that returns `Result`; where metadata for
module-internal visibility lives; class file version policy.
