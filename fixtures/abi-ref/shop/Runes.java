package shop;

import java.util.ArrayList;
import java.util.List;
import uira.rt.NonNull;
import uira.rt.Rune;

/** `fn first(s: String) -> Rune` and `fn all(s: String) -> List[Rune]`, to test that markers survive in a jar. */
public final class Runes {
    private Runes() {}

    public static @Rune int first(@NonNull String s) { return s.codePointAt(0); }

    public static @NonNull List<@Rune Integer> all(@NonNull String s) {
        List<@Rune Integer> out = new ArrayList<>();
        s.codePoints().forEach(out::add);
        return out;
    }
}
