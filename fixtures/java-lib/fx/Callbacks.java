package fx;

import java.util.function.*;

/** Java calling back into code that Uira wrote. */
public final class Callbacks {
    private Callbacks() {}

    public interface Handler {
        String handle(String input);
    }

    /** Passes the argument through, and hands the callback's result back (it may be null). */
    public static String call(Handler h, String arg) { return h.handle(arg); }

    /** Java passes null as the argument: a Uira callback declared `(String) -> String` must not see it as a String. */
    public static String callWithNull(Handler h) { return h.handle(null); }

    public static String fromSupplier(Supplier<String> s) { return s.get(); }

    /** Applies the function to every element; the elements may include null. */
    public static int count(Iterable<String> items, Function<String, Integer> f) {
        int total = 0;
        for (String s : items) total += f.apply(s);
        return total;
    }

    /** A callback that throws is passed through unchanged. */
    public static void run(Runnable r) { r.run(); }
}
