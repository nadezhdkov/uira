**BLOCKING**
- None found. Commit `1032cfb` resolves the round 32 blocker.

**NON-BLOCKING**
- Confirmed assignment to `?Iterable[String]` followed by the Java call compiles without diagnostics.
- Verifier probes confirm mutable List assignment, mismatched type arguments, and nullable-to-non-null conversion remain rejected.
- The regression test covers the previous failure; comments and changelog now accurately describe the nominal view.

Read-only review with in-memory probes; no files written.