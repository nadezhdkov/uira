**BLOCKING**

- **P2 — Iterable assignment still produces an internal compiler error.** [IrVerifier.java:243](/home/hope/Documents/projects/uira-stub-paths/prototype/src/uirac/IrVerifier.java:243) retains the blanket read-only restriction that the checker now exempts for `Iterable`.

  Given Java `static Iterable<String> items()`, this reproduces it:

  ```uira
  var xs = Iter.items()
  xs = ["a"]
  ```

  The checker accepts it, but verification reports:
  `U0999: xs of type ?Iterable[String] assigned [String]`.

  Align `IrVerifier.accepts` with the checker’s Iterable exception while retaining nullness, invariant type arguments, and rejection of read-only-to-mutable List assignment. The new call test misses this because call arguments are verified against erased descriptors.

**NON-BLOCKING**

- **Field resolution fix is correct.** Recursive interface-first traversal resolves `FieldC.X` to `FieldJ.X`, nullable and unchecked, rather than the superclass constant. Access checking occurs after resolution, preserving non-public shadowing. Confirmed against the built fixture.

- **Direct Iterable calls are fixed.** `Generic.joinAll(["a", "b"])` passes checking and verification. Matching typed `List<T>` does not permit mutation: `assign` still rejects passing a read-only list to it.

- **`JDK_SUPERS` introduces no unsound subtype relationship.** All three edges are valid JVM relationships; reverse and unrelated conversions remain rejected. It does not bypass nullness or invariant argument checks in `accepts`. Its limited transitivity can cause conservative rejection, not unsafe acceptance.

- **`override` now works in both orders.** Confirmed identical non-null, checked field types without conflicts. Disagreeing stubs and contradictory Java annotations remain errors.

- **Leading-zero indices are fixed.** Confirmed U0403 for `<00>`, `<01>`, and `param 00`; the regex retains canonical zero and the four-digit limit.

- **Changelog correction is accurate.** One wording caveat: “nothing in [Iterable] can modify the list” is too strong—`iterator().remove()` can mutate supporting implementations. This does not invalidate the nominal subtype conversion.

Read-only review with in-memory probes against the existing compiler build; no files written or full rebuild performed.