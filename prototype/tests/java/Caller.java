import demo.GreetingsFile;
import java.lang.reflect.*;
import uira.rt.*;

/**
 * Plain Java 21 calling what the Uira compiler wrote: the proof that the round trip works. Compiled by javac against the
 * generated classes only; run with -Xverify:all.
 */
public final class Caller {
    static int passed, failed;
    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }
    /** The exception thrown by `r`, or null when nothing is thrown (a check on a missing exception then fails instead of vanishing). */
    static Throwable thrown(Runnable r) { try { r.run(); return null; } catch (Throwable t) { return t; } }

    static void throwsA(Class<? extends Throwable> type, Runnable r, String what) {
        try { r.run(); failed++; System.out.println("FAIL: " + what + " (nothing thrown)"); }
        catch (Throwable t) { if (t.getClass() == type) passed++; else { failed++; System.out.println("FAIL: " + what + " (threw " + t + ")"); } }
    }

    public static void main(String[] a) throws Exception {
        that(GreetingsFile.clamp(5, 0, 3) == 3 && GreetingsFile.clamp(-5, 0, 3) == 0 && GreetingsFile.clamp(2, 0, 3) == 2, "clamp: both branches and the fall-through");
        that(GreetingsFile.inc(41) == 42 && GreetingsFile.twice(1) == 3, "a function calls another of the same file");
        that(GreetingsFile.describe(-1).equals("negative") && GreetingsFile.describe(0).equals("zero") && GreetingsFile.describe(9).equals("positive"), "if/else with returns on every path");
        that(GreetingsFile.length(null) == 0 && GreetingsFile.length("abc") == 3, "a ?String is checked, then used as String");
        that(GreetingsFile.orDefault(null, "x").equals("x") && GreetingsFile.orDefault("y", "x").equals("y"), "`if s != null { return s }` narrows");
        that(GreetingsFile.shout("  hi ").equals("HI"), "trim().toUpperCase() through two non-null stubs");
        that(GreetingsFile.sameText("a", "a") && !GreetingsFile.sameText("a", "b"), "a Bool from a Java call");
        that(GreetingsFile.parse("42") == 42, "Integer.parseInt");
        that(GreetingsFile.greet("ana").equals("hello ana"), "a library call that honours its stub");
        that(GreetingsFile.maybe("k").equals("k") && GreetingsFile.maybe("") == null, "an unstubbed Java result is ?String and can be returned as such");

        // The contract is enforced where Java breaks it.
        throwsA(NumberFormatException.class, () -> GreetingsFile.parse("x"), "a Java exception passes through unchanged (no wrapping)");
        throwsA(BoundaryViolation.class, () -> GreetingsFile.lookup("k"), "a stub that is wrong is caught at the call: BoundaryViolation");
        throwsA(BoundaryViolation.class, () -> GreetingsFile.shout(null), "Java passes null to a String parameter: BoundaryViolation at entry");
        throwsA(BoundaryViolation.class, () -> GreetingsFile.greet(null), "...in every public function");
        throwsA(ArithmeticException.class, () -> GreetingsFile.inc(Integer.MAX_VALUE), "Int overflow does not wrap");
        Throwable atEntry = thrown(() -> GreetingsFile.shout(null)), atCall = thrown(() -> GreetingsFile.lookup("k"));
        that(atEntry instanceof BoundaryViolation && atEntry.getMessage().contains("demo.GreetingsFile.shout(s)"), "the message says where: " + atEntry);
        that(atCall instanceof BoundaryViolation && atCall.getMessage().contains("Lib.hostile"), "...and which Java call broke the promise: " + atCall);
        throwsA(BoundaryViolation.class, () -> GreetingsFile.second("a", null), "the entry check covers every parameter, not only the first");
        that(GreetingsFile.second("ab", "c") == 3, "...and passes when none is null");
        throwsA(BoundaryViolation.class, () -> GreetingsFile.ignored("k"), "a checked result that is thrown away is still checked");
        throwsA(ArithmeticException.class, () -> GreetingsFile.dec(Integer.MIN_VALUE), "Int subtraction overflow does not wrap");
        that(GreetingsFile.dec(5) == 4, "subtraction");

        that(GreetingsFile.declared() == null, "`let x: ?String = null` keeps its declared type (a reference slot)");
        that(GreetingsFile.nullFirst(null) && !GreetingsFile.nullFirst("a"), "`null == s` is the same test as `s == null`");
        that(GreetingsFile.nested(-20, "t").equals("very negative") && GreetingsFile.nested(-1, "t").equals("negative") && GreetingsFile.nested(0, "t").equals("t") && GreetingsFile.nested(3, "t").equals("positive"),
                "returns on every path of nested ifs, with branch-local lets of different types");
        demo.lib.Lib.TRACE.setLength(0);
        GreetingsFile.order();
        that(demo.lib.Lib.TRACE.toString().equals("ab"), "arguments are evaluated left to right: " + demo.lib.Lib.TRACE);
        demo.lib.Lib.TRACE.setLength(0);
        GreetingsFile.receiverFirst();
        that(demo.lib.Lib.TRACE.toString().equals("rx"), "the receiver is evaluated before the arguments: " + demo.lib.Lib.TRACE);
        that(GreetingsFile.one() == 1, "a static method of an interface is invoked as an interface method");
        that(GreetingsFile.childN(new demo.lib.Child()) == 7, "a method declared in a package-private base is called through the public subclass");

        // The ABI of ADR 0002 as Java reflection sees it.
        Class<?> c = GreetingsFile.class;
        that(c.getName().equals("demo.GreetingsFile") && Modifier.isFinal(c.getModifiers()), "greetings.uira in package demo is the final class demo.GreetingsFile");
        Method length = c.getMethod("length", String.class);
        that(Modifier.isStatic(length.getModifiers()), "a function is a public static method");
        that(length.getAnnotatedParameterTypes()[0].isAnnotationPresent(Nullable.class), "`?String` parameter carries @Nullable");
        that(c.getMethod("shout", String.class).getAnnotatedParameterTypes()[0].isAnnotationPresent(NonNull.class), "`String` parameter carries @NonNull");
        that(c.getMethod("shout", String.class).getAnnotatedReturnType().isAnnotationPresent(NonNull.class), "`String` return carries @NonNull");
        that(c.getMethod("maybe", String.class).getAnnotatedReturnType().isAnnotationPresent(Nullable.class), "`?String` return carries @Nullable");
        that(c.getMethod("clamp", int.class, int.class, int.class).getReturnType() == int.class, "Int is a primitive int");
        that(c.getMethod("sameText", String.class, String.class).getReturnType() == boolean.class, "Bool is a primitive boolean");

        System.out.println("Caller: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
