package uira.rt;

/**
 * The error of a `Result` (ADR 0023). A Uira type, not a `Throwable`: building one fills no stack trace, because an error is an expected result and not
 * a crash. A program defines its own errors by implementing it. The compiler declares the same interface in its prelude; this is the class the generated
 * code links to.
 */
public interface Error {
    /** What went wrong, for a person. */
    String message();

    /** The error that caused this one, or null. */
    @Nullable Error cause();
}
