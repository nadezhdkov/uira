package demo.gen;

/** Java interfaces that Uira classes implement (M2 PR 20): callbacks Java calls, with null, into code Uira wrote. */
public final class Handlers {
    private Handlers() {}

    public interface Handler {
        String handle(String input);
        default String twice(String s) { return handle(s) + handle(s); }
    }

    public interface Counter {
        int add(int a, int b);
        void reset();
    }

    /** A superinterface: whoever implements `Named` implements `handle` too. */
    public interface Named extends Handler {
        String name();
    }

    /** The parameter is declared nullable: Uira must say `?String`. */
    public interface Maybe extends Handler {
        String describe(@Nullable String s);
    }

    /** A generic interface: not supported yet (U0901). */
    public interface Gen<T> {
        T get();
    }

    public abstract static class Base {}

    public static String call(Handler h, String s) { return h.handle(s); }
    public static String callNull(Handler h) { return h.handle(null); }
    public static String twice(Handler h, String s) { return h.twice(s); }
    public static int addVia(Counter c) { return c.add(2, 3); }
    public static String describe(Maybe m, @Nullable String s) { return m.describe(s); }
    public static String nameOf(Named n) { return n.name() + ":" + n.handle("x"); }
    public static void resetVia(Counter c) { c.reset(); }
}
