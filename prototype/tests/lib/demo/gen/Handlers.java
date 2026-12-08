package demo.gen;

import java.util.List;

/** Java interfaces that Uira classes implement (M2 PR 20): callbacks Java calls, with null, into code Uira wrote. */
public final class Handlers {
    private Handlers() {}

    public interface Handler {
        String handle(String input);
        default String twice(String s) { return handle(s) + handle(s); }
    }

    public interface Counter {
        int add(int a, int b);
        void reset();
    }

    /** A superinterface: whoever implements `Named` implements `handle` too. */
    public interface Named extends Handler {
        String name();
    }

    /** The parameter is declared nullable: Uira must say `?String`. */
    public interface Maybe extends Handler {
        String describe(@Nullable String s);
    }

    /** A generic interface: not supported yet (U0901). */
    public interface Gen<T> {
        T get();
    }

    /** A default method that promises a non-null result: a Uira override cannot return `?String`. */
    public interface Promising {
        default @NonNull String label() { return "promise"; }
    }

    /** Two unrelated interfaces declare `get` with the same descriptor; only `Sure` promises non-null. The order of the supertypes must not matter. */
    public interface Vague { String get(); }
    public interface Sure { @NonNull String get(); }

    /** A child supplies a default for the abstract method of its parent: the class need not write it. */
    public interface Parent { String part(); }
    public interface Child extends Parent { default String part() { return "default part"; } }

    /** Two unrelated defaults with one descriptor: the class must choose. */
    public interface DefA { default String who() { return "a"; } }
    public interface DefB { default String who() { return "b"; } }

    /** A method with type parameters of its own. */
    public interface Poly { <T> T pick(T a); }

    /** `List<String>` in and out. */
    public interface Names { List<String> names(List<String> in); }

    /** Two abstract overloads with the same number of parameters. */
    public interface Over { String f(String s); String f(int a); }

    /** A class type variable nested in a result. */
    public interface Items<T> { List<T> items(); }
    public interface Strs extends Items<String> {}

    /** A default getter that promises non-null: a `pub var name ?String` would override it. */
    public interface Named2 { default @NonNull String getName() { return "n"; } }

    public abstract static class Base {}

    public interface Op { int apply(int a, int b); }
    public interface Tag { String tag(String s); }
    public interface Two { void a(); void b(); }
    public interface Wide { long wide(long x, boolean up); }
    public static int fold(Op op, int a, int b) { return op.apply(a, b); }
    public static String tagged(Tag t, String s) { return t.tag(s); }
    public static void runTwice(Runnable r) { r.run(); r.run(); }
    public static void two(Two t) { t.a(); }
    public static long widen(Wide w, long x) { return w.wide(x, true); }
    public interface Both2 extends Vague, Sure {}
    public interface Both3 extends Sure, Vague {}
    public interface DefBase { default String f() { return "f"; } }
    public interface Redecl extends DefBase { String f(); String g(); }
    interface Hidden { void go(); }
    public static void hidden(Hidden h) { h.go(); }
    public static String both2(Both2 b) { return b.get(); }
    public static String both3(Both3 b) { return b.get(); }
    public static void redecl(Redecl r) { r.g(); }
    public static String call(Handler h, String s) { return h.handle(s); }
    public static String callNull(Handler h) { return h.handle(null); }
    public static String twice(Handler h, String s) { return h.twice(s); }
    public static int addVia(Counter c) { return c.add(2, 3); }
    public static String describe(Maybe m, @Nullable String s) { return m.describe(s); }
    public static String nameOf(Named n) { return n.name() + ":" + n.handle("x"); }
    public static void resetVia(Counter c) { c.reset(); }
    public static String label(Promising p) { return p.label(); }
    public static String get(Sure s) { return s.get(); }
    public static String part(Child c) { return c.part(); }
    public static String who(DefA a) { return a.who(); }
    public static String hand(Handler... hs) { return "n=" + hs.length; }
    public static String kind(Object o) { return "object"; }
    public static String kind(CharSequence c) { return "charseq"; }
    public static String kind(String s) { return "string"; }
    public static String num(long n) { return "long"; }
    public static String num(Object o) { return "object"; }
    public static String num(int n) { return "int"; }
    public static String amb(String s) { return "s"; }
    public static String amb(StringBuilder b) { return "b"; }
    public static String two(Handler a, Object b) { return "ho"; }
    public static String two(Object a, Handler b) { return "oh"; }
    public static String va(String a, String... r) { return "ss" + r.length; }
    public static String va(Object... r) { return "o" + r.length; }
    public static String tail(Object... r) { return "tailO"; }
    public static String tail(String... r) { return "tailS"; }
    public static String tail2(String... r) { return "tail2S"; }
    public static String tail2(StringBuilder... r) { return "tail2B"; }
    public static String amb2(int a, long b) { return "il"; }
    public static String amb2(long a, int b) { return "li"; }
    public static String coll(Object o) { return "object"; }
    public static String coll(Iterable<String> c) { return "iterable"; }

    /** `set(T)` and `set(long)`: for a `Box<Long>` the `T` one needs boxing. */
    public static final class Box<T> {
        public String set(T v) { return "T"; }
        public String set(long v) { return "long"; }
    }
    public static Box<Long> boxLong() { return new Box<>(); }

    public static String which(Object o) { return "object"; }
    public static String which(Handler h) { return "handler"; }
}
