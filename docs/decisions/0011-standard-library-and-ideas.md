# 0011: Our own standard library, derived JSON, single-file run

Status: proposed. Input: round 13 with Codex (`rounds/13-*`), after the owner pasted parts of the Kof language site and said Uira may
have its own standard libraries. Decisions marked *conditional* wait for evidence in M3.

## Context

Uira's value is not a bigger library: it is the contract (non-null means non-null, failures are values, Java stays usable). Java
already has libraries for everything. The question is where Java's types cannot say what Uira promises, and a thin Uira layer can.

## Decision 1: a small, contract-driven standard library (`uira.std`)

A module belongs in `uira.std` only if **all** hold:

1. the need recurs in backend services;
2. Uira can give a **materially stronger contract** than the Java API (typed recovery, non-null guarantees, resource ownership);
3. the scope is bounded;
4. someone maintains its compatibility and its adversarial tests.

Anything else stays a Java library, used through stubs ([ADR 0008](0008-stubs.md)): domain frameworks, competing architectures, and
APIs that Java plus a stub already serve well.

- **Thin wrappers over Java are allowed** (`java.time`, `java.net.http`, JDBC) when they add typed recovery, null guarantees or resource ownership; not
  when they only shorten names. An HTTP wrapper must say who cancels and who closes a stream; a JDBC wrapper must say who owns the
  transaction and the connection.
- **No application platform:** no service container, no discovery by convention, no annotation scanning, no integrated lifecycle. That
  is the road to another Spring, and Uira does not want one.
- **Versioning:** each std artifact has its own semantic version and declares the compiler and runtime range it works with; a tested set
  is bundled. Stubs are versioned against the Java artifacts they describe. A compiler-generated codec needs an explicit codec ABI check.
- **First five modules**, because they make existing promises usable: `core` (`Result`, essential contracts), `collections` (the checked
  views and builders of ADR 0006), `text` (strict Unicode, `Rune`), `time` (typed values over `java.time`), `json` (safe ingress of
  external data, conditional on Decision 2).

## Decision 2: derived JSON codecs (conditional, M3 experiment)

`json.decode[T](text)` returns `Result[T, DecodeError]`, where `T` is a concrete Uira record or enum. The codec is **generated at compile
time** from the type: no reflective allocation, no field injection, no general reified generics. A generic caller passes an explicit
`Codec[T]`. A shape the compiler cannot derive is a named compile-time error.

The contract that keeps the promise (to be frozen in its own ADR before implementation):

- A missing or null value for a non-null field fails; for a `?T` field it is `none`; there are no implicit constructor defaults.
- Unknown fields and duplicate keys are rejected at first. Nested elements are validated before the record is constructed.
- `Rune` accepts exactly one Unicode scalar and rejects lone surrogates. `Decimal` reads the numeric token exactly, never through `Double`.
- A sealed enum has one explicit tagged representation; an unknown tag fails. Resource limits (depth, size) are documented.
- Errors carry a path and a reason. Malformed input is a **value** (`Err`), never a panic.

Jackson and Gson stay usable Java libraries, but a stub cannot certify an object graph they build by reflection: their output goes through
an explicit, validated conversion into Uira data.

## Decision 3: `uira run file.uira`, as a launcher (after M2, not a v1 blocker)

Compile the file as one module and run one documented entry point. The classpath is the supported JDK and the bundled runtime, plus an
explicit resolved classpath with matching stubs. **No** dependency coordinates, downloads, project discovery or manifests in the file
header: that would be an undocumented package manager. Anything bigger goes to Gradle.

## What we do not copy from Kof

Per-target "available" labels for everything, one language for many targets by implication, module names presented as maturity, and
"remove ceremony" where it hides lifecycle or failure semantics. We keep what is demonstrable: honest per-feature status and **named
gaps** (a feature the compiler does not support is U0901 and names its milestone). JVM-only is a strength until another backend has
funded conformance work.

## Consequences

- The charter's non-goals change: serialization is no longer blanket-deferred (narrow derived codecs are in scope); ORM, DI and an
  integrated web framework stay out of v1.
- M3 gains codec adversarial tests; M4 gains artifact compatibility gates.

## Open questions

1. The wire contract of JSON, including numbers beyond `Double`, and the representation of sealed enums.
2. Whether `core` is part of the compiler's runtime jar or its own artifact.
3. Who maintains a std module when its Java wrapper target changes (for example the HTTP client).
