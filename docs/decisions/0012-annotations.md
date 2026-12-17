# 0012: Annotations and compiler attributes

Status: proposed. Input: Harpia's attribute design (`docs/decisions/0006`, `0008`, `0016` in the Harpia repository) and round 14 with Codex
(`rounds/14-*`). The owner asked that Uira reuse Harpia's annotation ideas.
**Superseded by [ADR 0021](0021-leave-java-interop.md)** (accepted 2026-12-17) for Java annotations: `@Name` is U0103 and they are removed from the compiler. Compiler attributes and derives (Komodo) come back after the core, in their own ADR.

## What is taken from Harpia

- **An attribute stays on the declaration it is written on.** It does not follow a value. A protection that must follow a value is a
  *type* (Harpia: `Secret[T]`), because the checker already checks every place a value goes.
- **Attributes generate code at compile time** and are checked by the compiler (`@derive`, `@test`, `@secret`, `@tailrec` in Harpia).
- **An unsupported attribute is a named error**, never silent. In Uira the code is U0901 with the milestone, not Harpia's E0299.

## Decision

### Two mechanisms, one syntax

Both are written `@Name(args)`.

| | Java annotation | Compiler attribute |
|---|---|---|
| Resolves to | an annotation interface on the classpath | a name reserved under `uira.compiler` |
| Written | `import org.junit.jupiter.api.Test` then `@Test`, or fully qualified | `@uira.compiler.derive(Json)`, or imported |
| Effect | **emitted** into the class file according to its retention | **consumed** by the compiler; never emitted as a Java annotation |
| Who can add one | anyone, from Java | only the compiler (no user-defined attributes in v1) |

Capitalization never classifies a name; an ambiguous import is an error; an unknown name is a diagnostic.

### What v1 supports for Java annotations

- **Targets:** classes, interfaces, fields, methods, constructors, parameters, record components, type parameters and type uses with nested
  generic and array paths. The use-site selectors `@field:`, `@getter:`, `@param:`, `@file:` of ADR 0002 are kept. Package and module
  annotations are deferred and rejected explicitly.
- **Values:** named elements, `value` shorthand, defaults, primitive and `String` constants, class literals (`Foo.class`), enum constants,
  arrays, nested annotations. `null`, calls, unknown elements and missing required values are errors.
- **Retention** is read from the annotation type: `SOURCE` is validated and omitted; `CLASS` (the default) goes to
  `RuntimeInvisibleAnnotations`; `RUNTIME` goes to `RuntimeVisibleAnnotations`, with the parameter and type-use attributes where they apply.
  `@Target`, `@Retention`, `@Repeatable` and `@Inherited` are read; repeated annotations get their container, illegal duplicates are errors.
- **Records:** an annotation on a component follows each target that applies: the component, the field, the implicit accessor, the canonical
  constructor parameter, and the corresponding type for a type-use annotation. An **explicit** accessor and the parameters of an explicit
  non-compact constructor do not inherit it; a compact constructor's parameters do. Tested against `javac` output.
- **Custom annotation interfaces stay Java-authored in v1.**

### Executable acceptance, not "the annotation is there"

A visible `@Entity` proves nothing. The tests that count: JUnit 5 discovers and runs an instance `@Test` method (a static file function is
not one); Jackson honours `@JsonProperty` on a Uira record; JPA and Spring support are tested against what they actually need
(constructors, access, proxy-compatible classes) and are claimed only when the test passes.

### What is adopted from Harpia, and what is not

| Harpia | Uira |
|---|---|
| `@derive(Eq, Hash, Debug)` | **No.** Records already give `equals`, `hashCode` and `toString`. |
| `@derive` for codecs | Only as the derived JSON of [ADR 0011](0011-standard-library-and-ideas.md), conditional on M3; the attribute is optional syntax, not a requirement. |
| `@builder` | Deferred. |
| `@env` / `@secret` config loading | Deferred. First, ordinary typed loaders returning `Result`. |
| `@tailrec` and `recur` | Deferred. When added: verified self tail calls lowered to loops, preserving argument evaluation order. |
| `@test` | **No.** Use JUnit. A competing test annotation would not run in Java tools. |
| `Secret[T]` | An opaque wrapper type with explicit `expose`, redacted display and no implicit codec. Narrower than Harpia's: the JVM cannot wipe memory, and a wrapper cannot forbid every Java logging call. Not in M1. |

### No user-defined attributes or processors in v1

A user-defined compiler attribute is a macro system, and Java annotation processing (JSR 269) needs a processing environment, a language
model, rounds and generated-file handling that Uira would have to implement or bridge. Processors written for `javac` internals will not
necessarily work. So: no claim of Micronaut or processor-based framework support in v1. The later options are a generation bridge or
Java-authored adapters, decided with evidence.

### Annotations and the nullness promise

An annotation cannot initialize a field or certify nullness. A `T` field needs definite initialization in Uira code; "the framework will
fill it later" is rejected. Prefer checked constructor injection. Objects that Jackson, Gson or JPA fill by reflection enter Uira through an explicit,
validated conversion; mutation after validation breaks the guarantee, so the result is copied or its reads are checked. Annotation
arguments are never null; what a framework does with them is a separate boundary.

## Consequences

- M1 includes the annotation foundation (resolution, target and retention checking, emission, record propagation); frameworks are M2 and M3.
- A new error range use: annotation errors are `U02xx` (resolution) and `U09xx` (deferred); codes are assigned with the code.

## Open questions

1. `@file:` and package annotations: how a Uira file maps to the file class's annotations.
2. Whether `uira.compiler` attributes are versioned with the compiler or with the std library.
3. Whether Java-authored custom annotation interfaces are enough for the first users.
