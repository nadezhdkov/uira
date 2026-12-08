# 0006: Collections

Status: proposed.

## Decision
- `[T]`, `List[T]`, `Map[K, V]`, `Set[T]` are read-only views, not immutable snapshots.
- `MutList`, `MutMap`, `MutSet` are the `java.util` interfaces; default factories create `ArrayList`,
  `LinkedHashMap` and `LinkedHashSet` (stable iteration order).
- `let` fixes the binding, not the contents. Builders return read-only views.
- Persistent collections are a later library.

## TODO
Recommended before M0: a Java parameter whose collection type is unknown requires a mutation-capable argument
(`MutList` etc.); a read-only view needs an explicit copy to be passed to it. Equality
and hashing across `List` and `MutList`; element checks at the boundary.
