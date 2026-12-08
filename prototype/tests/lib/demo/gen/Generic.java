package demo.gen;

import java.util.*;

/** Java generic signatures, fields and nullness on type paths, as Uira sees them (M2 PR 18). */
public final class Generic {
    /** `MutList[String]`: the elements are `String`, checked as they are read. */
    public static List<String> names() { return new ArrayList<>(List.of("ana", "bia")); }

    /** Nested type arguments: `MutMap[String, MutList[Int]]`. */
    public static Map<String, List<Integer>> groups() {
        Map<String, List<Integer>> m = new LinkedHashMap<>();
        m.put("odd", List.of(1, 3));
        m.put("even", List.of(2));
        return m;
    }

    /** The class file says the elements may be null: `MutList[?String]`. */
    public static List<@Nullable String> maybeNames() { return Arrays.asList("x", null); }

    /** No contract on the elements, and one is null: reading it panics. */
    public static List<String> poisoned() { return Arrays.asList("ok", null); }

    /** A wildcard keeps the raw type: Uira has no `out` projections yet. */
    public static List<? extends Number> numbers() { return List.of(1, 2.5); }

    /** A lower bound: a stub cannot address it yet. */
    public static void fill(List<? super Integer> sink) { sink.add(7); }

    /** A typed parameter: `MutList[String]`. */
    public static int count(List<String> xs) { return xs.size(); }

    /** A mutable static field: `?String`. */
    public static String label = "start";

    /** A compile-time constant: `String`, never null. */
    public static final String VERSION = "1.0";

    /** A static field a stub says is non-null, and which is null: reading it panics. */
    public static String unset = null;

    /** The class file says nullable; a stub that says non-null conflicts with it unless it is marked `override`. */
    public static @Nullable String annotated = "a";

    /** An instance field. */
    public int size = 3;
    public String name = "gen";

    /** Null, for a field initialiser that is not a constant. */
    public static String nothing() { return null; }

    /** A typed `Iterable` parameter: a read-only `[String]` may be passed. */
    public static String joinAll(Iterable<String> xs) { return String.join("+", xs); }

    /** A typed `Iterable` result: a `[String]` may be assigned to a variable of this type. */
    public static Iterable<String> items() { return List.of("i"); }

    public static Generic make() { return new Generic(); }

    public static void setLabel(String s) { label = s; }
}
