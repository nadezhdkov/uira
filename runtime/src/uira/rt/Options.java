package uira.rt;

/** `.expect(message)` on a `?T`: the value, or a panic with the message when it is null. */
public final class Options {
    private Options() {}

    public static Object expect(Object value, String message) {
        if (value == null) throw new Panic(message);
        return value;
    }
}
