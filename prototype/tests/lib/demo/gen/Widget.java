package demo.gen;

/** A Java base class as frameworks write them (M2 item 23): constructors, a hook the constructor calls, a final method, an abstract method. */
public class Widget {
    /** What `hook` saw while the constructor ran. */
    public String seen = "not run";
    public final String label;

    public Widget() { this("plain"); }

    protected Widget(String label) {
        this.label = label;
        hook();
    }

    /** Called by the constructor, before any subclass field is set. */
    protected void hook() {}

    public final String tag() { return "[" + label + "]"; }

    public String render() { return label; }

    public String nullable(String s) { return s; }

    /** Java may pass null here, and says so. */
    public String maybe(@Nullable String s) { return s == null ? "none" : s; }

    /** An abstract base: the subclass must say how to size itself. */
    public abstract static class Sized extends Widget {
        protected Sized(String label) { super(label); }
        public abstract int size();
        public String render() { return label + ":" + size(); }
    }

    public static final class Sealed extends Widget {}

    /** Only a parameterised constructor: a subclass must call `super(...)`. */
    public static class Titled extends Widget {
        protected Titled(String title) { super(title); }
    }
}
