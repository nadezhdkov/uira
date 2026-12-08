package uirac;

/** Types of the subset: Int, Bool, Unit, references with nullness, the type of `null`, and the error type. */
public sealed interface Ty {
    enum Prim implements Ty { INT, LONG, BOOL, UNIT, NULL, ERROR }
    /** A class by internal name (`java/lang/String`); `nullable` is the `?` of the type. */
    record Ref(String cls, boolean nullable) implements Ty {}

    Ty STRING = new Ref("java/lang/String", false);

    default String show() {
        return switch (this) {
            case Prim p -> switch (p) { case INT -> "Int"; case LONG -> "Long"; case BOOL -> "Bool"; case UNIT -> "Unit"; case NULL -> "null"; case ERROR -> "<error>"; };
            case Ref r -> (r.nullable ? "?" : "") + r.cls.substring(r.cls.lastIndexOf('/') + 1);
        };
    }

    /** Local variable slots the type takes: `Long` takes two. */
    default int width() { return this == Prim.LONG ? 2 : 1; }
    default boolean isInteger() { return this == Prim.INT || this == Prim.LONG; }

    default Ty withNullable(boolean n) { return this instanceof Ref r ? new Ref(r.cls, n) : this; }
    default boolean isNullableRef() { return this instanceof Ref r && r.nullable; }
}
