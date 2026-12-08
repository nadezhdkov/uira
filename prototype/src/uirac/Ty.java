package uirac;

import java.util.List;

/** Types of the subset: Int, Bool, Unit, references with nullness, the type of `null`, and the error type. */
public sealed interface Ty {
    enum Prim implements Ty { INT, LONG, BOOL, UNIT, NULL, ERROR }
    /** A class by internal name (`java/lang/String`); `nullable` is the `?` of the type. */
    record Ref(String cls, boolean nullable, List<Ty> args, boolean readOnly) implements Ty {
        public Ref(String cls, boolean nullable) { this(cls, nullable, List.of(), false); }
        public Ref(String cls, boolean nullable, List<Ty> args) { this(cls, nullable, args, false); }
        /** `[T]`: a read-only view, a `java.util.List` with one type argument (ADR 0006). `MutList[T]` is the same class, writable. */
        public boolean isList() { return readOnly && cls.equals(LIST) && args.size() == 1; }
    }

    /** The mutable collection types of ADR 0006: the name in the program, the Java interface, the class a constructor builds, and the number of type arguments. */
    record MutKind(String name, String iface, String impl, int arity) {}
    List<MutKind> MUT = List.of(new MutKind("MutList", "java/util/List", "java/util/ArrayList", 1), new MutKind("MutMap", "java/util/Map", "java/util/LinkedHashMap", 2),
            new MutKind("MutSet", "java/util/Set", "java/util/LinkedHashSet", 1));
    static MutKind mutNamed(String name) { return MUT.stream().filter(k -> k.name().equals(name)).findFirst().orElse(null); }

    String LIST = "java/util/List";
    static Ref list(Ty elem) { return new Ref(LIST, false, List.of(elem), true); }

    Ty STRING = new Ref("java/lang/String", false);

    default String show() {
        return switch (this) {
            case Prim p -> switch (p) { case INT -> "Int"; case LONG -> "Long"; case BOOL -> "Bool"; case UNIT -> "Unit"; case NULL -> "null"; case ERROR -> "<error>"; };
            case Ref r when r.isList() -> (r.nullable ? "?" : "") + "[" + r.args.get(0).show() + "]";
            case Ref r -> {
                String simple = r.cls.substring(r.cls.lastIndexOf('/') + 1);
                if (!r.readOnly) for (MutKind k : MUT) if (k.iface.equals(r.cls) && k.arity == r.args.size()) simple = k.name;
                yield (r.nullable ? "?" : "") + simple + (r.args.isEmpty() ? "" : "[" + String.join(", ", r.args.stream().map(Ty::show).toList()) + "]");
            }
        };
    }

    /** Local variable slots the type takes: `Long` takes two. */
    default int width() { return this == Prim.LONG ? 2 : 1; }
    default boolean isInteger() { return this == Prim.INT || this == Prim.LONG; }

    default Ty withNullable(boolean n) { return this instanceof Ref r ? new Ref(r.cls, n, r.args, r.readOnly) : this; }
    default boolean isNullableRef() { return this instanceof Ref r && r.nullable; }
}
