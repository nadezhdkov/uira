The descriptor choice is sound; the path model and semantic rules are not ready to freeze. This is a source review; I did not run tests.

**Addressability.** `Outer<A>.Inner<B>` needs owner/inner traversal: current `<0>` reaches B, never A. `List<? extends @Nullable T>` needs a wildcard-bound step after `<0>`. Type-variable *uses* already accept contracts, including generic-method returns/parameters selected by erased descriptor; declarations and indexed intersection bounds lack targets. Varargs work as arrays (`param N`, `param N[]`). `Class<?>` supports root nullness, but `<0>` reaches the wildcard, not its bound; those semantics need definition.

Enum constants work as fields; interface default methods work under their declaring interface. Records expose fields/accessors, but component declarations and canonical-constructor parameters lack complete coverage. Constructors require `<init>` plus a void-returning descriptor and explicit parameter-index rules. Declaration bounds/components could be deferred with explicit unsupported diagnostics; constructors are too common to leave ambiguous.

**Reflection.** Exact JVM descriptors include return types: a bridge and implementation with different returns are distinguishable; duplicate name+full-descriptor methods cannot coexist in a valid class. Synthetic methods remain addressable, but need a contract-propagation policy.

`Method.getParameters()` works without `-parameters`; names are synthesized, so numeric indexing is fine. Constructor support must reconcile descriptor slots, implicit enclosing-instance parameters, synthetic parameters, and annotated/generic parameter metadata—never assume source indices match.

`getDeclaredMethods()` excludes inherited members. Resolve contracts at the declaring class, preserving generic substitution and enclosing annotation scopes. `Class.forName(..., false, ...)` correctly avoids initialization; missing dependencies, malformed signatures and linkage failures can still escape. Reflection also misses CLASS-retained annotations, notably JetBrains annotations.

**Merge.** Conflict-unless-`override` is reasonable after annotation semantics are normalized. Currently `fromJava` silently keeps the last recognized annotation: contradictory annotations need diagnostics with both provenances. Package/enclosing `@NullMarked` and narrower `@NullUnmarked` are ignored. `@Nullable T` is nullness added to a substituted type; unannotated T can retain parametric nullness, which a binary nullable/nonnull default cannot represent. See the [JSpecify specification](https://jspecify.dev/docs/spec/).

Two agreeing stubs, one with `override`, **are handled** by `anyMatch`; disagreeing stubs still conflict.

**Ranges and hostile input.** This is not Maven ordering: stripping qualifiers equates `1.0-rc1`, `1.0-SNAPSHOT` and `1.0`; the test explicitly blesses that error. Maven orders prereleases below release. The range regex accepts invalid singleton delimiters and empty endpoints, while omitting unions. See [Maven’s specification](https://maven.apache.org/pom.html#Version_Order_Specification).

Alphabetic/oversized numeric version segments and enormous parameter/path indices throw `NumberFormatException`. `readAllLines` permits memory exhaustion; malformed UTF-8 escapes as IOException. Coordinates are ignored; headers may appear late, libraries may be absent, and contractless members escape validation. Inactive ranges bypass descriptor/path validation while still loading classes.

**Test vacuity.** `Check` genuinely fails without `-ea`, and positive map lookups prevent wholly empty success. However, “every contract” is unchecked: no exact expected map, annotation-only results, generic defaults, real annotation libraries, constructor metadata, adversarial inputs, or reversed merge orders. Helper-default assertions do not exercise resolution.

Five changes before freezing, in order:

1. Define JVM-aligned targets, owner/wildcard paths, constructor indices and explicit exclusions.
2. Specify annotation conflicts, scoped defaults, substitution and override provenance.
3. Enforce library identity and genuine Maven range/version semantics.
4. Bound parsing resources and convert malformed input/metadata into diagnostics.
5. Require exact-map and adversarial interoperability acceptance tests.

**BLOCKING**