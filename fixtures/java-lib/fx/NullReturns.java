package fx;

import java.util.*;

/** Every way a Java method can hand a null to code that was promised none. */
public final class NullReturns {
    private NullReturns() {}

    /** Unannotated: Uira must see `?String`. */
    public static String unannotated() { return null; }

    /** Annotated non-null and honest. Uira may see `String`; the boundary still checks. */
    public static @NonNull String honest() { return "ok"; }

    /** Annotated non-null and lying: the boundary check must catch it. */
    public static @NonNull String lying() { return null; }

    /** Annotated nullable: Uira must see `?String`. */
    public static @Nullable String declaredNullable() { return null; }

    /** The list is fine; one element is null. Reading element 1 as `String` must fail. */
    public static List<String> listWithNull() { return Arrays.asList("a", null, "c"); }

    /**
     * A non-null list that holds a null although `List<String>` promises strings: with no stub on its elements Uira reads it as
     * `MutList[String]` and checks each element as it is read. (`listWithNull` has a stub that says its elements are nullable.)
     */
    public static @NonNull List<String> poisonedList() { return Arrays.asList("a", null, "c"); }

    /**
     * A non-null `String[]` that holds a null: with no stub on its elements Uira reads it as `Array[String]` and checks each element as it is read.
     * (`arrayWithNull` has a stub that says its elements are nullable.)
     */
    public static @NonNull String[] poisonedArray() { return new String[] {"a", null}; }

    /** An array with a null element. */
    public static String[] arrayWithNull() { return new String[] {"a", null}; }

    /** A map with a null value. */
    public static Map<String, String> mapWithNullValue() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("k", null);
        return m;
    }

    /** A mutable list that Java code can poison after Uira has seen it. */
    public static final List<String> SHARED = new ArrayList<>(List.of("x"));

    /** A public field that is null until someone sets it. */
    public static String field = null;

    /** Two annotations that contradict each other: a stub must not paper over it. */
    public static @NonNull @Nullable String contradictory() { return null; }

    /** A parameter that accepts null on purpose. */
    public static String orDefault(@Nullable String s) { return s == null ? "default" : s; }

    /** A parameter that does not accept null (unannotated, throws NPE). */
    public static int length(String s) { return s.length(); }
}
