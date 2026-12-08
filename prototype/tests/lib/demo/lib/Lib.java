package demo.lib;

/** A Java library the Uira program calls. `hostile` is documented to never return null and does; the stub believes the docs. */
public final class Lib {
    private Lib() {}

    public static String hostile(String key) { return null; }

    public static String greeting(String name) { return "hello " + name; }

    public static String maybe(String key) { return key.isEmpty() ? null : key; }
}
