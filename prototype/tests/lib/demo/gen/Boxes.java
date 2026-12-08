package demo.gen;

import java.util.Optional;
import java.util.function.Supplier;

/** Java classes Uira constructs (M2 item 21): generic ones with explicit type arguments, and plain ones. */
public final class Boxes {
    private Boxes() {}

    public static class Cell<T> {
        private T value;
        public Cell() {}
        public Cell(T value) { this.value = value; }
        public T get() { return value; }
        public void set(T v) { value = v; }
        public @NonNull T sure() { return value; }
        public String show() { return "Cell(" + value + ")"; }
    }

    public static class Pair<A, B> {
        private final A a; private final B b;
        public Pair(A a, B b) { this.a = a; this.b = b; }
        public A first() { return a; }
        public B second() { return b; }
        public Pair(A a, B b, String ignored) { this(a, b); }
    }

    public static class Lazy<T> {
        private final Supplier<T> s;
        public Lazy(Supplier<T> s) { this.s = s; }
        public T force() { return s.get(); }
    }

    public static class Runner {
        private final Supplier<String> s;
        public Runner(Supplier<String> s) { this.s = s; }
        public String run() { return s.get(); }
    }

    public static class Counter {
        public final int start;
        public Counter() { this(0); }
        public Counter(int start) { this.start = start; }
        public Counter(String text) { this(text.length()); }
        public Counter(long big) { this((int) big + 1000); }
        public int next() { return start + 1; }
    }

    public static @NonNull Optional<String> found() { return Optional.of("here"); }
    public static @NonNull Optional<String> missing() { return Optional.empty(); }
    public static @NonNull Optional<Integer> number() { return Optional.of(9); }

    /** A generic parent with a default method: the subclass overrides it with a covariant, unannotated return. */
    public interface Source<T> { default @NonNull T get() { return null; } }
    public static class Names implements Source<String> { @Override public String get() { return null; } }
    public static class Inherits implements Source<String> {}

    public static abstract class Shape { public Shape() {} }
    public interface Marker {}
    static class Hidden { public Hidden() {} }
    public static class Throws { public Throws() { throw new IllegalStateException("ctor"); } }

    public static class Bound<T extends Number> {
        private final T v;
        public Bound(T v) { this.v = v; }
        public @NonNull T get() { return v; }
    }
    public static class Both<T extends Number & Comparable<T>> {
        public Both(T v) {}
    }
    public static class Chain<T, U extends T> {
        public Chain(U u) {}
    }
    public class Inner<T> {
        public Inner(T v) {}
    }
    public static String describe(Bound<Integer> b) { return "bound " + b.get(); }
    public static class CmpStr<T extends Comparable<String>> {
        public CmpStr(T v) {}
    }
    public static class Ser<T extends java.io.Serializable> {
        public Ser(T v) {}
        public String ok() { return "ser"; }
    }
    public static @NonNull String[] names() { return new String[] {"a"}; }
    public static class Loose<T> {
        private final Object v;
        public <U extends T> Loose(U v) { this.v = v; }
        public <U extends Number> void bounded(Sink<U> other) {}
        public <U, V extends U> void viaBound(Sink<U> dst, V value) { dst.v = value; }
        public @NonNull Object get() { return v; }
    }
    public static class Sink<T> {
        private Object v;
        public Sink() {}
        public <U> void put(Sink<U> dst, U value) { dst.v = value; }
        public <U> void both(U a, U b) { v = a; }
        public <U> void lone(U a) { v = a; }
        public @NonNull Object get() { return v; }
    }
}
