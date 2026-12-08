import java.lang.reflect.*;
import java.util.*;

/** Java 21 using Uira enums as what they are: sealed classes with final nested variants (ADR 0002). */
public final class EnumCaller {
    static int passed, failed;
    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    // no `default`: javac accepts this only if the class is sealed and these are all its permitted variants
    static int radius(geo.Shape s) {
        return switch (s) {
            case geo.Shape.Circle c -> c.radius();
            case geo.Shape.Rect r -> r.w() * r.h();
            case geo.Shape.Empty e -> 0;
        };
    }

    public static void main(String[] a) throws Exception {
        that(geo.Shape.class.isSealed() && Modifier.isAbstract(geo.Shape.class.getModifiers()) && Modifier.isPublic(geo.Shape.class.getModifiers()), "a public abstract sealed class");
        Set<String> permitted = new TreeSet<>();
        for (Class<?> c : geo.Shape.class.getPermittedSubclasses()) permitted.add(c.getName());
        that(permitted.equals(Set.of("geo.Shape$Circle", "geo.Shape$Rect", "geo.Shape$Empty")), "permitted subclasses: " + permitted);
        that(radius(app.MainFile.make()) == 2 && radius(new geo.Shape.Rect(3, 4)) == 12 && radius(app.MainFile.empty()) == 0, "an exhaustive Java switch over the variants");
        that(Modifier.isFinal(geo.Shape.Circle.class.getModifiers()) && Modifier.isStatic(geo.Shape.Circle.class.getModifiers()) && geo.Shape.Circle.class.getEnclosingClass() == geo.Shape.class, "a final static member class");
        that(geo.Shape.Circle.class.getNestHost() == geo.Shape.class && geo.Shape.class.getNestMembers().length == 4, "nest host and members");
        that(app.MainFile.empty() == geo.Shape.Empty.INSTANCE, "a payloadless variant is a singleton");
        that(Modifier.isPrivate(geo.Shape.Empty.class.getDeclaredConstructors()[0].getModifiers()), "its constructor is private");
        that(app.MainFile.make().toString().equals("Circle[radius=2]") && app.MainFile.empty().toString().equals("Empty"), "toString");
        that(new geo.Shape.Rect(1, 2).equals(new geo.Shape.Rect(1, 2)) && new geo.Shape.Rect(1, 2).hashCode() == new geo.Shape.Rect(1, 2).hashCode()
                && !new geo.Shape.Rect(1, 2).equals(new geo.Shape.Rect(1, 3)) && !new geo.Shape.Rect(1, 2).equals(new geo.Shape.Circle(1)), "equals and hashCode");
        that(app.MainFile.twice() == 24, "a Uira function matches a variant built by another file");
        geo.Named.Tag t = (geo.Named.Tag) app.MainFile.tag();
        that(t.name().equals("t") && t.alias() == null, "accessors");
        Method m = geo.Named.Tag.class.getMethod("name");
        that(m.getAnnotatedReturnType().getAnnotations().length == 1 && m.getAnnotatedReturnType().getAnnotations()[0].annotationType().getName().equals("uira.rt.NonNull"), "@NonNull on the accessor");
        Method m2 = geo.Named.Tag.class.getMethod("alias");
        that(m2.getAnnotatedReturnType().getAnnotations()[0].annotationType().getName().equals("uira.rt.Nullable"), "@Nullable on a nullable accessor");
        try { new geo.Named.Tag(null, null); that(false, "null into a non-null component"); }
        catch (uira.rt.BoundaryViolation e) { that(e.getMessage().contains("name"), "the constructor rejects null: " + e.getMessage()); }
        try { geo.Shape.class.getDeclaredConstructor().newInstance(); that(false, "abstract"); } catch (InstantiationException | IllegalAccessException e) { that(true, "the enum class cannot be instantiated"); }
        System.out.println("EnumCaller: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
