package demo.lib;

/** A Java library the Uira program calls. `hostile` is documented to never return null and does; the stub believes the docs. */
public final class Lib {
    private Lib() {}

    public static String hostile(String key) { return null; }

    public static String greeting(String name) { return "hello " + name; }

    public static String maybe(String key) { return key.isEmpty() ? null : key; }

    /** The order in which Uira evaluates receivers and arguments is visible here. */
    public static final StringBuilder TRACE = new StringBuilder();

    public static String mark(String s) { TRACE.append(s); return s; }

    public static String join(String a, String b) { return a + b; }
}
