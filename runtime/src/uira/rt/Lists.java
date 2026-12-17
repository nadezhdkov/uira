package uira.rt;

import java.util.List;

/** Operations on a `MutList[T]` that the compiler calls as methods. */
public final class Lists {
    private Lists() {}

    /** `xs.sort()`: in place, by the natural order of `Int`, `Long` or `String` (the compiler allows no other element type). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void sort(List<?> xs) { ((List) xs).sort(null); }
}
