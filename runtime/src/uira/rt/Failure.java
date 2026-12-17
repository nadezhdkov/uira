package uira.rt;

/** The error `fail("message")` builds when the function's error type is `Error`: a message and no cause, and no stack trace (ADR 0023). */
public final class Failure implements Error {
    private final String message;

    public Failure(String message) { this.message = Boundary.nonNull(message, "Failure.message"); }

    @Override public String message() { return message; }

    @Override public @Nullable Error cause() { return null; }

    @Override public String toString() { return "Failure(" + message + ")"; }
}
