package uira.rt;

import java.util.ArrayList;
import java.util.List;

/** Builds the value of a list literal `[a, b, c]`: a read-only `java.util.List` (ADR 0006). An element is never null, so a null is a bug that panics. */
public final class ListBuilder {
    private final ArrayList<Object> items = new ArrayList<>();

    public ListBuilder add(Object item) {
        if (item == null) throw new Panic("a list element is null");
        items.add(item);
        return this;
    }

    public List<Object> build() { return List.copyOf(items); }
}
