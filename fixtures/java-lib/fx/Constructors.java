package fx;

/** A superclass constructor that calls an overridable method before the subclass has initialised its fields. */
public abstract class Constructors {
    /** What the override saw. */
    public static volatile String observed = "not run";

    protected Constructors() {
        init();
    }

    protected abstract void init();

    /** A mutable bean as persistence frameworks want it: no-arg constructor, setters. */
    public static class Bean {
        private String name;

        public Bean() {}

        public String getName() { return name; }

        public void setName(String name) { this.name = name; }
    }
}
