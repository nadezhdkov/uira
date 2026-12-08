package fx;

import java.util.*;

/** Generics as Java uses them: wildcards, bounded types, capture. */
public final class Wildcards {
    private Wildcards() {}

    /** Uira: `List[out Number]`, read-only for us. */
    public static List<? extends Number> numbers() { return List.of(1, 2.5, 3L); }

    /** Uira: `List[in Int]`, write-only for us. */
    public static void fill(List<? super Integer> sink) { sink.add(7); }

    /** Uira: `List[out Any?]`. */
    public static List<?> anything() { return Arrays.asList("s", 1, null); }

    /** Capture: the wildcard is captured by a helper. */
    public static void swapFirstTwo(List<?> list) { swapHelper(list); }

    private static <T> void swapHelper(List<T> list) {
        T first = list.get(0);
        list.set(0, list.get(1));
        list.set(1, first);
    }

    /** A bounded generic method with a recursive bound. */
    public static <T extends Comparable<? super T>> T max(Collection<? extends T> items) {
        Iterator<? extends T> it = items.iterator();
        T best = it.next();
        while (it.hasNext()) {
            T next = it.next();
            if (next.compareTo(best) > 0) best = next;
        }
        return best;
    }

    /** A raw type, which Java still allows. Uira must refuse or treat it as `List[Any?]`. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List raw() { return new ArrayList(Arrays.asList("a", 1)); }
}
