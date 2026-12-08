import java.lang.reflect.*;

/** Java 21 using Uira records as what they are: real Java records (ADR 0002). */
public final class RecordCaller {
    static int passed, failed;
    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    static String describe(Object o) {
        // a record deconstruction pattern only compiles and matches for a real record
        if (o instanceof shop.Item(String name, int qty, String note)) return name + "/" + qty + "/" + note;
        return "no match";
    }

    public static void main(String[] a) throws Exception {
        shop.Item it = app.MainFile.make();
        that(shop.Item.class.isRecord() && Modifier.isFinal(shop.Item.class.getModifiers()) && Modifier.isPublic(shop.Item.class.getModifiers()), "a public final java.lang.Record");
        that(it.name().equals("pen") && it.qty() == 3 && it.note() == null, "accessors");
        that(it.toString().equals("Item[name=pen, qty=3, note=null]"), "toString is Java's: " + it);
        that(it.equals(new shop.Item("pen", 3, null)) && it.hashCode() == new shop.Item("pen", 3, null).hashCode(), "equals and hashCode are structural");
        that(!it.equals(new shop.Item("pen", 4, null)), "different component, different record");
        that(describe(it).equals("pen/3/null"), "Java's record pattern matches a Uira record");
        that(app.MainFile.order().first().equals(it) && app.MainFile.order().count() == 2, "a record inside a record");
        that(app.MainFile.price() == 30, "a Uira function takes a record of another package");
        RecordComponent[] cs = shop.Item.class.getRecordComponents();
        that(cs.length == 3 && cs[0].getName().equals("name") && cs[1].getType() == int.class && cs[2].getName().equals("note"), "record components, in order");
        that(cs[0].getAnnotatedType().getAnnotations().length == 1 && cs[0].getAnnotatedType().getAnnotations()[0].annotationType().getName().equals("uira.rt.NonNull"), "a non-null component carries @NonNull");
        that(cs[2].getAnnotatedType().getAnnotations().length == 1 && cs[2].getAnnotatedType().getAnnotations()[0].annotationType().getName().equals("uira.rt.Nullable"), "a nullable component carries @Nullable");
        that(cs[0].getAccessor().getAnnotatedReturnType().getAnnotations().length == 1, "the accessor's return carries the marker");
        that(shop.Item.class.getDeclaredConstructors()[0].getAnnotatedParameterTypes()[0].getAnnotations().length == 1, "the constructor's parameter carries the marker");
        try { new shop.Item(null, 1, null); that(false, "null into a non-null component"); }
        catch (uira.rt.BoundaryViolation e) { that(e.getMessage().contains("shop.Item(name)"), "a Java caller cannot put null into a non-null component: " + e.getMessage()); }
        that(new shop.Item("x", 1, null).note() == null, "a nullable component accepts null");
        System.out.println("RecordCaller: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
