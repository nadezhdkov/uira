package uira.rt;

/** The error `fail("message")` builds when the function's error type admits it (`!T`, or `Result[T, Throwable]`): an exception with a message and no checked-ness. */
public final class Failure extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public Failure(String message) { super(message); }
}
