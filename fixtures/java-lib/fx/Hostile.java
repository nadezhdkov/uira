package fx;

import java.io.*;
import java.util.*;

/** More ways to break "T is never null". */
public final class Hostile {
    private Hostile() {}

    /** A generic holder whose get() is declared non-null and returns null. */
    public static class Box<T> {
        public @NonNull T get() { return null; }
    }

    public interface Source<T> {
        default @NonNull T get() { return null; }
    }

    public static class Names implements Source<String> {
        @Override public String get() { return null; }   // a covariant override that also returns null
    }

    public static @NonNull Optional<String> nullOptional() { return null; }

    public static int varargsLength(String... xs) { return xs == null ? -1 : xs.length; }

    public static Integer[] boxedWithNull() { return new Integer[] {1, null}; }

    /** Like `boxedWithNull`, but non-null and with no stub on its elements: `Array[Integer]`, each element checked before it is unboxed. */
    public static @NonNull Integer[] poisonedBoxed() { return new Integer[] {1, null}; }

    public static char loneSurrogate() { return '\uD800'; }

    /** Deserialization skips the constructor: the field comes back null. */
    public static class Persisted implements Serializable {
        private static final long serialVersionUID = 1L;
        public transient String value = new String("set");
    }

    public static Persisted roundTrip(Persisted p) throws IOException, ClassNotFoundException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) { out.writeObject(p); }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return (Persisted) in.readObject();
        }
    }
}
