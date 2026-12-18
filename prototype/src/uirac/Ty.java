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
        /** A Java array: `cls` is the JVM array descriptor (`[I`, `[Ljava/lang/String;`, `[[I`) and `args` holds the element type as Uira sees it. */
        public boolean isArray() { return cls.startsWith("[") && args.size() == 1; }
        /** The JVM descriptor of the component (`I`, `Ljava/lang/String;`, `[I`) of an array. */
        public String componentDesc() { return cls.substring(1); }
        /** Is an `Int`, `Long` or `Bool` element stored as a boxed `Integer`, `Long` or `Boolean` (`Integer[]`)? */
        public boolean boxedElems() { return isArray() && cls.startsWith("[L") && (args.get(0) == Prim.INT || args.get(0) == Prim.LONG || args.get(0) == Prim.BOOL); }
    }

    /** The mutable collection types of ADR 0006: the name in the program, the Java interface, the class a constructor builds, and the number of type arguments. */
    record MutKind(String name, String iface, String impl, int arity) {}
    List<MutKind> MUT = List.of(new MutKind("MutList", "java/util/List", "java/util/ArrayList", 1), new MutKind("MutMap", "java/util/Map", "java/util/LinkedHashMap", 2),
            new MutKind("MutSet", "java/util/Set", "java/util/LinkedHashSet", 1));
    static MutKind mutNamed(String name) { return MUT.stream().filter(k -> k.name().equals(name)).findFirst().orElse(null); }

    String LIST = "java/util/List";
    String RESULT = "uira/rt/Result";
    String ERROR = "uira/rt/Error";

    /** The JVM descriptor of an element type as an array stores it: `Int` is `I` (an `int[]`), a class `Ljava/lang/String;`, an array its own descriptor. */
    private static String elemDesc(Ty elem) {
        return switch (elem) {
            case Prim p -> switch (p) { case INT -> "I"; case LONG -> "J"; case BOOL -> "Z"; default -> throw new IllegalArgumentException("no array of " + p); };
            case Ref r -> r.isArray() ? r.cls : "L" + r.cls + ";";
        };
    }

    /** `Array[T]` as a program writes it: an `int[]` for `Int`, a `String[]` for `String`. (Boxed `Integer[]` arrives from Java only.) */
    static Ref array(Ty elem, boolean nullable) { return new Ref("[" + elemDesc(elem), nullable, List.of(elem), false); }
    static Ref list(Ty elem) { return new Ref(LIST, false, List.of(elem), true); }

    Ty STRING = new Ref("java/lang/String", false);

    default String show() {
        return switch (this) {
            case Prim p -> switch (p) { case INT -> "Int"; case LONG -> "Long"; case BOOL -> "Bool"; case UNIT -> "Unit"; case NULL -> "null"; case ERROR -> "<error>"; };
            case Ref r when r.cls.equals(RESULT) && r.args.size() == 2 && !r.readOnly -> {            // `!T` is a `Result[T, Error]`
                String t = r.args.get(0).show();
                yield (r.nullable ? "?" : "") + (r.args.get(1) instanceof Ref e && e.cls.equals(ERROR) && !e.nullable ? "!" + t : "Result[" + t + ", " + r.args.get(1).show() + "]");
            }
            case Ref r when r.isList() -> (r.nullable ? "?" : "") + "[" + r.args.get(0).show() + "]";
            case Ref r when r.isArray() -> (r.nullable ? "?" : "") + "Array[" + (r.boxedElems() ? r.cls.substring(r.cls.lastIndexOf('/') + 1, r.cls.length() - 1) : r.args.get(0).show()) + "]";
            case Ref r when r.nullable && r.args.isEmpty() && (r.cls.equals("java/lang/Integer") || r.cls.equals("java/lang/Long")) -> "?" + (r.cls.equals("java/lang/Integer") ? "Int" : "Long");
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
