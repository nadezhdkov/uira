package fx;

import java.io.IOException;

/** Exceptions as Java throws them. Identity and stack trace must survive. */
public final class Exceptions {
    private Exceptions() {}

    public static final class AppException extends IOException {
        public AppException(String message, Throwable cause) { super(message, cause); }
    }

    /** The last exception this class threw, so a test can compare identities. */
    public static volatile Throwable lastThrown;

    public static void checked() throws IOException {
        throw remember(new IOException("checked"));
    }

    public static void subclass() throws IOException {
        throw remember(new AppException("app", new IllegalStateException("cause")));
    }

    public static void unchecked() {
        throw remember(new IllegalArgumentException("unchecked"));
    }

    public static void error() {
        throw remember(new AssertionError("error"));
    }

    public static int fine() { return 1; }

    private static <T extends Throwable> T remember(T t) {
        lastThrown = t;
        return t;
    }
}
