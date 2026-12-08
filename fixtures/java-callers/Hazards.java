import fx.*;
import java.io.IOException;
import java.util.*;
import uira.rt.Boundary;
import uira.rt.BoundaryViolation;

/**
 * Direction Uira -> Java. Each block is what the generated code must do for a call into the hostile library
 * (`fixtures/java-lib`), written by hand with the runtime's `Boundary`. When the compiler exists, the same scenarios
 * are written in Uira and must behave the same.
 */
public final class Hazards {
    public static void main(String[] args) {
        // Unannotated and annotated returns.
        Check.control(NullReturns.unannotated() == null, "an unannotated return can be null: Uira must type it ?String");
        Check.control(NullReturns.declaredNullable() == null, "a @Nullable return: ?String");
        Check.control(NullReturns.lying() == null, "the lying @NonNull return really is null");
        Check.that(Boundary.nonNull(NullReturns.honest(), "NullReturns.honest").equals("ok"), "an honest @NonNull return passes the check");
        BoundaryViolation lie = Check.throwsA(BoundaryViolation.class,
                () -> Boundary.nonNull(NullReturns.lying(), "fx.NullReturns.lying"), "a lying @NonNull return");
        Check.that(lie != null && lie.getMessage().contains("NullReturns.lying"), "the violation names the Java member");

        // Elements of containers: the container is fine, the element is not.
        List<String> list = NullReturns.listWithNull();
        Check.that(Boundary.nonNull(list.get(0), "listWithNull[0]").equals("a"), "element 0 reads as String");
        Check.throwsA(BoundaryViolation.class, () -> Boundary.nonNull(list.get(1), "fx.NullReturns.listWithNull[1]"), "element 1 is null");
        Check.throwsA(BoundaryViolation.class, () -> Boundary.nonNull(NullReturns.arrayWithNull()[1], "arrayWithNull[1]"), "array element");
        Check.throwsA(BoundaryViolation.class,
                () -> Boundary.nonNull(NullReturns.mapWithNullValue().get("k"), "mapWithNullValue[k]"), "map value");

        // A view over a Java list is live: Java can poison it after Uira looked.
        List<String> view = NullReturns.SHARED;
        Check.that(Boundary.nonNull(view.get(0), "SHARED[0]").equals("x"), "the shared list reads fine at first");
        view.add(null);
        Check.throwsA(BoundaryViolation.class, () -> Boundary.nonNull(view.get(1), "SHARED[1]"), "...and a later null is caught on read");

        // Public mutable field.
        Check.control(NullReturns.field == null, "a public field can be null: Uira must type it ?String");

        // Parameters: a nullable one accepts none; the other throws if given null.
        Check.that(NullReturns.orDefault(null).equals("default"), "a @Nullable parameter accepts none");
        Check.throwsA(NullPointerException.class, () -> NullReturns.length(null), "an unannotated parameter rejects null: Uira must not pass ?T");

        // Callbacks: Java passes null; the Uira handler must see a boundary violation, not a null String.
        Check.that(Callbacks.fromSupplier(() -> "s").equals("s"), "a supplier written in Uira");
        Check.that(Callbacks.count(Arrays.asList("a", "bb"), String::length) == 3, "a function over elements");
        Check.control(Check.throwsA(NullPointerException.class, () -> Callbacks.count(Arrays.asList("a", null), String::length), "unguarded callback") != null,
                "a null element reaches an unguarded callback");
        Check.throwsA(BoundaryViolation.class,
                () -> Callbacks.count(Arrays.asList("a", null), s -> Boundary.nonNull(s, "count.item").length()),
                "the guarded counterpart: a null element is a BoundaryViolation, not an NPE");
        RuntimeException thrown = new RuntimeException("from the callback");
        Check.that(Check.throwsA(RuntimeException.class, () -> Callbacks.run(() -> { throw thrown; }), "a callback that throws") == thrown,
                "a throwing callback passes through Java unchanged");

        // Wildcards and capture.
        List<? extends Number> numbers = Wildcards.numbers();
        double sum = 0;
        for (Number n : numbers) sum += Boundary.nonNull(n, "numbers[i]").doubleValue();
        Check.that(sum == 6.5, "List[out Number] reads as Number");
        List<Number> sink = new ArrayList<>();
        Wildcards.fill(sink);
        Check.that(sink.equals(List.of(7)), "List[in Int] accepts an Int (and nothing can be read back as Int)");
        List<?> anything = Wildcards.anything();
        Check.that(anything.size() == 3 && anything.get(2) == null, "List[out Any?]: reads give ?Any");
        List<String> pair = new ArrayList<>(List.of("a", "b"));
        Wildcards.swapFirstTwo(pair);
        Check.that(pair.equals(List.of("b", "a")), "a wildcard captured by a Java helper");
        Check.that(Wildcards.max(List.of(3, 9, 4)) == 9, "a recursive bound: T extends Comparable<? super T>");
        @SuppressWarnings("rawtypes") List raw = Wildcards.raw();
        Check.that(raw.size() == 2, "a raw type exists: Uira must read it as List[Any?] or refuse it with an error");

        // Exceptions: identity and stack trace survive a try[E].
        IOException io = Check.throwsA(IOException.class, () -> sneaky(Exceptions::checked), "checked");
        Check.that(io == Exceptions.lastThrown, "the IOException caught is the one thrown");
        Check.that(io != null && io.getStackTrace()[0].getMethodName().equals("checked"), "its stack trace starts where Java threw it");
        IOException app = Check.throwsA(IOException.class, () -> sneaky(Exceptions::subclass), "subclass");
        Check.that(app instanceof Exceptions.AppException && app.getCause() instanceof IllegalStateException, "a subclass is caught by try[IOException], cause kept");
        Check.that(Check.throwsA(IllegalArgumentException.class, Exceptions::unchecked, "unchecked") == Exceptions.lastThrown, "an unchecked exception is not an IOException: it propagates");
        Check.that(Check.throwsA(AssertionError.class, Exceptions::error, "error") == Exceptions.lastThrown, "an Error propagates");

        // Constructors: the hazard Uira must prevent by setting fields before calling super.
        class Sub extends Constructors {
            final String name = String.valueOf("set");  // not a constant, so javac cannot inline it
            @Override protected void init() { observed = String.valueOf(name); }
        }
        new Sub();
        Check.control(Constructors.observed.equals("null"),
                "CONTROL: javac initialises subclass fields after super(), so an override sees null. The acceptance test for the Uira "
                        + "compiler (fixtures/README.md) is the opposite: it must observe \"set\"");
        Constructors.Bean bean = new Constructors.Bean();
        Check.control(bean.getName() == null, "a bean is null until its setter runs: a Uira class meant for frameworks needs ?String or a constructor");

        // More hostile Java: generics, defaults, Optional, varargs, boxing, surrogates, deserialization, reflection.
        Check.control(new Hostile.Box<String>().get() == null, "Box<String>.get() declared non-null returns null");
        Check.throwsA(BoundaryViolation.class, () -> { String s = Boundary.nonNull(new Hostile.Box<String>().get(), "Box.get"); }, "a generic non-null return is checked after substitution");
        Check.throwsA(BoundaryViolation.class, () -> Boundary.nonNull(new Hostile.Names().get(), "Names.get"), "a covariant override returning null is checked");
        Hostile.Source<String> viaInterface = new Hostile.Names();
        Check.throwsA(BoundaryViolation.class, () -> Boundary.nonNull(viaInterface.get(), "Source.get"), "...and through the interface receiver");
        Check.throwsA(BoundaryViolation.class, () -> Boundary.nonNull(Hostile.nullOptional(), "nullOptional"), "a null Optional is a violation, not an empty one");
        Check.that(Hostile.varargsLength((String[]) null) == -1 && Hostile.varargsLength((String) null) == 1,
                "Java distinguishes a null array from an array holding null: Uira passes the second only for ?String");
        Integer[] boxed = Hostile.boxedWithNull();
        Check.throwsA(BoundaryViolation.class, () -> { int x = Boundary.nonNull(boxed[1], "boxedWithNull[1]"); }, "a null boxed element is checked before unboxing");
        Check.control(Hostile.loneSurrogate() == '\uD800', "a Java char can be a lone surrogate: Char keeps it, Rune must refuse it");
        Check.that(!Character.isValidCodePoint(0x110000) && Character.isSurrogate('\uD800'), "what a Rune check must reject: past U+10FFFF and surrogates");
        try {
            Hostile.Persisted back = Hostile.roundTrip(new Hostile.Persisted());
            Check.control(back.value == null, "deserialization skips the constructor: the field is null");
        } catch (Exception e) {
            Check.that(false, "round trip failed: " + e);
        }
        try {
            var f = shop.Lookup.Found.class.getDeclaredField("order");
            f.setAccessible(true);
            shop.Lookup.Found found = new shop.Lookup.Found(new shop.Order(1, "Ana"));
            f.set(found, null);
            Check.control(true, "reflection can null a final field of an ordinary class");
            Check.throwsA(BoundaryViolation.class, () -> Boundary.nonNull(found.order(), "Found.order"), "...so a read through checked access still catches it");
        } catch (Exception e) {
            Check.control(false, "reflection test failed: " + e);
        }

        Check.finish("Hazards");
    }

    interface Throwing { void run() throws Exception; }

    /** Runs an action that declares a checked exception, rethrowing without wrapping, as bytecode can. */
    static void sneaky(Throwing action) {
        try {
            action.run();
        } catch (Exception e) {
            Hazards.<RuntimeException>rethrow(e);
        }
    }

    @SuppressWarnings("unchecked")
    static <E extends Throwable> void rethrow(Throwable t) throws E { throw (E) t; }
}
