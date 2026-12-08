# Uira

A small language for the JVM for backend services. Pronounced approximately "wee-RAH" (from Tupi *uirá*, "bird").

> **Status: design only, nothing is implemented.** The charter says what we intend; `docs/` has the pages and
> `docs/decisions/` the decisions. The first milestone (M0) is an interop experiment between Uira and Java.

**Promise:** non-null means non-null, recoverable failures are values, and Java libraries remain directly usable
within documented limits.

- [CHARTER.md](CHARTER.md): vision, agreed decisions, non-goals, milestones.
- [docs/](docs/README.md): the language documentation (design stage).
- [NAMES.md](NAMES.md): how the name was chosen.
- [rounds/](rounds/): the discussion between Claude and Codex that produced the charter.

Sister project: [Harpia](https://github.com/nadezhdkov/harpia), a language that compiles to C.

## Try the fixtures

`make fixtures` needs a Java 21 JDK and nothing else. See [fixtures/README.md](fixtures/README.md).
