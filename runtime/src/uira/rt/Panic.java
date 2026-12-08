package uira.rt;

/** An unrecoverable error: an overflow, an index out of range, a broken contract. Keeps its stack trace. */
public class Panic extends RuntimeException {
    public Panic(String message) { super(message); }

    /**
     * The end of a program that panicked: `panic: <message>` on standard error, the stack trace, exit code 1. A Java exception nobody caught is
     * a panic too (ADR 0001) and is named by its class. Generated `main` methods call this from a catch-all handler.
     */
    public static void exit(Throwable t) {
        String message = t instanceof Panic ? String.valueOf(t.getMessage())
                : t.getClass().getName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
        System.out.flush();
        System.err.println("panic: " + message);
        t.printStackTrace();
        System.err.flush();
        System.exit(1);
    }
}
