package uira.rt;

/** What ADR 0002 says `Result[T, E]` is, written by hand: a sealed class with `Ok` and `Err`. */
public abstract sealed class Result<T, E extends Throwable> permits Result.Ok, Result.Err {
    private Result() {}

    public abstract boolean isOk();

    /** What generated code calls (the erased factories): `Ok(value)`; the value of a `Unit` result is `Unit.INSTANCE`. */
    public static Result<Object, Throwable> ok(Object value) { return new Ok<>(value); }

    /**
     * `e?` on an `Err`: the same object goes on, once its error is known to be an `errorType` (Java can build an `Err` of any throwable and pass it as a
     * `Result[T, IOException]`). Reaching here the result is not an `Ok`.
     */
    public static <T, E extends Throwable> Result<T, E> propagated(Result<T, E> r, Class<?> errorType, String where) {
        Throwable e = ((Err<T, E>) r).error();
        if (!errorType.isInstance(e)) throw new BoundaryViolation(where + ": the error is a " + e.getClass().getName() + ", not a " + errorType.getName());
        return r;
    }

    /** `Err(error)`: the error is never null. */
    public static Result<Object, Throwable> err(Throwable error) { return new Err<>(error); }

    public static final class Ok<T, E extends Throwable> extends Result<T, E> {
        private final T value;

        public Ok(T value) { this.value = value; }

        public T value() { return value; }

        @Override public boolean isOk() { return true; }

        @Override public String toString() { return "Ok(" + value + ")"; }
    }

    public static final class Err<T, E extends Throwable> extends Result<T, E> {
        private final E error;

        public Err(E error) { this.error = Boundary.nonNull(error, "Err.error"); }

        public E error() { return error; }

        @Override public boolean isOk() { return false; }

        @Override public String toString() { return "Err(" + error + ")"; }
    }
}
