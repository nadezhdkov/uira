# 0004: Visibility and modules

Status: PROVISIONAL. The spelling (`pub`) and the module-internal default are replaced by [ADR 0022](0022-minimal-syntax-grammar.md) once that is accepted: `public` / `private` on each declaration, public by default.
The spelling (`pub`) and the module-internal default are **replaced by [ADR 0022](0022-minimal-syntax-grammar.md)** (accepted 2026-12-17): `public` by default, `private` on a declaration.

## Decision
- A **module** is a build artifact; a package is a namespace. Words: `pub` and `private` (file-local at the top level,
  class-local inside a class).
- Defaults: top-level and concrete methods module-internal; record components public and read-only; class fields
  private; interface requirements public. Visibility is capped by the containing type.
- The JVM has no artifact-wide visibility, so module-internal members are emitted public with a compiler-only marker
  that other compilations read and enforce.

## Consequence
Todo: define module identity and how the marker is kept in class files. A Java caller in another artifact can call a
module-internal member directly (it is public in the class file; no reflection is needed), ignoring the marker; the
language does not promise to stop it, only to stop its own code.
