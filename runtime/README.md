# Runtime (`uira-runtime`)

The small Java library every compiled Uira program links against (ADR 0002): `Panic` and `BoundaryViolation`, `Boundary.nonNull`,
the type-use markers `@NonNull`, `@Nullable` and `@Rune`, `Unit`, `Result` (not used by the compiler before M2), and the checked integer
arithmetic of `Ints`. Plain Java 21 source with no dependencies, so any Java project can use the jar; the compiler emits calls into it by name.

`Panic.exit(Throwable)` is what a generated `main` calls when anything escapes: `panic: <message>` on standard error, a stack trace,
exit code 1.

It is built by `make fixtures` and `make roundtrip` with `javac --release 21`; a published artifact comes with the Gradle work (M3).
