The documents are already misleading: “nothing is implemented,” “design only,” and M0 “in progress” contradict your stated completion. Fix that before borrowing anyone’s status language. Also, **M3 and v1 are not alternatives**: M3 should prove a feature; M4 decides whether it ships.

1. **JSON: M3 experiment, conditional v1 inclusion.** “Annotation-free” is useful; “configuration-free serialization” is a trap. Derive codecs from Uira records/enums at compile time, without reflective allocation, field injection, or general reified generics. `json.decode[T](text)` returns `Result[T, DecodeError]`. The shorthand requires a concrete derivable type; generic callers pass an explicit `Codec[T]`. Unsupported shapes produce named compile-time diagnostics.

   Smallest safe contract: missing or null non-null fields fail; missing/null `?T` fields become `none`; no implicit constructor defaults. Reject unknown fields and duplicate keys initially. Validate nested elements before constructing records. `Rune` accepts exactly one Unicode scalar, rejecting lone surrogates. `Decimal` parses the numeric token exactly, never through `Double`; enforce documented resource limits. Sealed enums use one explicit tagged representation; unknown tags fail. Errors carry paths and reasons. Malformed input is a value-level failure, never a null-contract panic.

   Jackson/Gson remain usable Java libraries, but a nullness stub cannot certify a reflectively manufactured object graph. Their output needs explicit validated conversion into Uira data; generated codecs must not imply those libraries preserve Uira constructor invariants.

2. **Single-file run: yes, as a launcher, not another build system.** Compile a file as one module and invoke one documented entry point. Default classpath: the supported JDK and bundled Uira runtime. Allow an explicit resolved classpath plus matching stubs; reuse normal conflict diagnostics and boundary checks. No dependency coordinates, downloads, ambient project discovery, or source-header manifests. Transitive dependencies, version mediation and reproducibility otherwise turn “one file” into an undocumented package manager. Beyond the bundled case, direct users to Gradle. Schedule after M2; do not make it a v1 blocker.

3. **Own stdlib: yes; ownership is a maintenance obligation.** Admission requires broadly recurring needs, a materially stronger Uira contract, bounded scope, and maintainers responsible for compatibility and adversarial tests. Domain frameworks, competing architectures and APIs adequately served by Java plus stubs stay outside.

   Thin wrappers are allowed when they add typed recovery, null guarantees or resource ownership—not merely shorter names. `java.time` fits readily; HTTP requires explicit cancellation/stream ownership; JDBC wrappers must specify transaction and connection ownership. No service container, discovery conventions, annotation scanning or integrated application lifecycle: that is the road to another Spring.

   Publish std artifacts with independent semantic versions and declared compiler/runtime compatibility ranges; bundle a tested set. Compiler-generated codecs require an explicit codec ABI compatibility check. Version stubs against the Java artifacts they describe.

   First five: **core** (`Result`, essential contracts); **collections** (promised checked views/builders); **text** (strict Unicode); **time** (typed Java-backed values); **json** (safe external-data ingress, conditional on M3). These make existing promises usable.

4. **Kof: copy demonstrable convenience, not platform breadth.** Based on the supplied pitch, reject blanket “Disponível,” target parity by implication, module names presented as maturity, and “remove ceremony” used to hide lifecycle or failure semantics. Keep per-target status and named gaps. JVM-only remains a strength until another backend has funded conformance work.

Concrete charter changes:

- Replace blanket serialization deferral with narrowly derived codecs; keep ORM, DI and integrated web frameworks outside v1.
- Add stdlib admission, versioning and wrapper rules above.
- Freeze the JSON wire contract in an ADR before implementation.
- Bound single-file execution to the existing compiler and resolved-classpath model.
- Mark M0 complete; record Java 25 as implementation language separately from emitted JVM target.
- Add M3 codec adversarial tests and M4 artifact compatibility gates; synchronize purpose and roadmap status.

RECOMMEND: Own a small, contract-driven stdlib; prove derived JSON in M3, ship it conditionally in v1, and refuse an application platform.