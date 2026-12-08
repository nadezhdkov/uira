package uira.rt;

/** An unrecoverable error: an overflow, an index out of range, a broken contract. Keeps its stack trace. */
public class Panic extends RuntimeException {
    public Panic(String message) { super(message); }
}
