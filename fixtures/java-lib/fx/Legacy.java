package fx;

import java.util.*;

/**
 * An old library with no nullness annotations at all. Its documentation promises more than its types say: this is the
 * case stub files exist for. Without a stub, every reference return is `?T` for Uira.
 */
public final class Legacy {
    private Legacy() {}

    /** Documented: never null. */
    public static String trimmed(String s) { return s.trim(); }

    /** Documented: the list and its elements are never null. */
    public static List<String> names() { return List.of("a", "b"); }

    /** Documented: keys are never null; a value is null when the variable is unset. */
    public static Map<String, String> env() {
        Map<String, String> m = new HashMap<>();
        m.put("HOME", "/home");
        m.put("UNSET", null);
        return m;
    }

    /** Documented: never null, no null elements. */
    public static String[] args() { return new String[] {"x"}; }

    /** Returns null when there is no such key: the default for an unannotated return. */
    public static String find(String key) { return null; }

    /** Documented: accepts null and treats it as empty. */
    public static String orEmpty(String s) { return s == null ? "" : s; }

    public static int count() { return 0; }
}
