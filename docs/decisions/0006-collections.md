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

## M1 prototype

`[T]` is a `java.util.List` built immutable (`List.copyOf`); `MutList[T]`, `MutMap[K, V]` and `MutSet[T]` are the `java.util` interfaces, built as an
`ArrayList`, a `LinkedHashMap` and a `LinkedHashSet`. A `MutList[T]` is accepted where a `[T]` is wanted, never the reverse, and a `[T]` is not passed to Java
code that can modify it. `==` on collections is not supported yet (list equality is still open). The read-only `List[T]`, `Map[K, V]` and `Set[T]` names are not
implemented. A raw Java API that adds a wrong class to a `MutList[T]` is found when the element is read, by a failed cast (a panic in `fn main`), not by a boundary violation. Changelogs 0.0.18 and 0.0.20.
