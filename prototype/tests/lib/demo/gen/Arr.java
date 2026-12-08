package demo.gen;

/** Java arrays as Uira sees them (M2 PR 19): `Array[T]`, boxed elements, nested arrays and varargs. */
public final class Arr {
    private Arr() {}

    public static String[] names() { return new String[] {"ana", "bia", "caio"}; }
    public static int[] squares(int n) { int[] xs = new int[n]; for (int i = 0; i < n; i++) xs[i] = i * i; return xs; }
    public static long[] bigs() { return new long[] {10_000_000_000L, 2L}; }
    public static boolean[] flags() { return new boolean[] {true, false}; }
    public static Integer[] boxed() { return new Integer[] {10, 20, 30}; }
    public static String[][] grid() { return new String[][] {{"a", "b"}, {"c"}}; }

    public static String join(String[] xs) { return String.join(",", xs); }
    public static int sum(int[] xs) { int s = 0; for (int x : xs) s += x; return s; }

    public static int count(String... xs) { return xs.length; }
    public static String describe(String label, Object... xs) { return label + ":" + xs.length; }
    public static long total(long... xs) { long s = 0; for (long x : xs) s += x; return s; }
    public static int sumBoxed(Integer... xs) { int s = 0; for (Integer x : xs) s += x; return s; }

    /** A non-null array holding a null, with no contract on its elements. */
    public static String[] poisoned() { return new String[] {"ok", null}; }
    /** An array a stub says may hold nulls. */
    public static String[] maybeNulls() { return new String[] {"x", null}; }
    /** An array of nested arrays, one of them null. */
    public static String[][] holey() { return new String[][] {{"a"}, null}; }
    public static String[] nothing() { return null; }
    /** A fixed-arity overload and a varargs one: the fixed one wins for a single String. */
    public static String pick(String a) { return "fixed"; }
    public static String pick(String... xs) { return "varargs:" + xs.length; }

    /** A public array field. */
    public static String[] table = {"t1", "t2"};

    /** `@Nullable String[]`: the annotation is on the element (and on the method). `String @Nullable []` is on the array itself. */
    public static @Nullable String[] elemNullable() { return new String[] {"x", null}; }
    public static String @Nullable [] arrayNullable() { return new String[] {"a"}; }

    /** An Integer[] whose elements a stub says may be null: `?Int` elements are not expressible. */
    public static Integer[] boxedMaybe() { return new Integer[] {1, null}; }

    public static char[] chars() { return new char[] {'a'}; }
}
