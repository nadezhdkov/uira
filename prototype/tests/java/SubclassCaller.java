import demo.gen.Widget;
import java.io.*;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Java 21 using a Uira class that extends a Java class (ADR 0020): a real subclass, its overrides dispatch, the constructor ran Java's hook. */
public final class SubclassCaller {
    static int passed, failed;
    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    public static void main(String[] a) throws Exception {
        subclass.Late late = subclass.MainFile.make();
        that(Widget.class.isAssignableFrom(subclass.Late.class) && subclass.Late.class.getSuperclass() == Widget.class, "the class extends the Java class");
        Widget w = late;
        that(w.render().equals("set"), "Java calls the Uira override: " + w.render());
        that(w.tag().equals("[late]") && w.label.equals("late"), "Java's final method and field work on it");
        that(Modifier.isPublic(subclass.Late.class.getMethod("render").getModifiers()), "the override is public");
        that(!subclass.Late.class.getMethod("render").isBridge(), "a plain override, no bridge");
        that(w.seen.equals("not run"), "Java's own field is untouched: " + w.seen);

        // Serialization: a real round trip works; an object whose field was left unset (what a hostile stream does) never gives a null `String`.
        subclass.Saved saved = subclass.MainFile.saved();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) { out.writeObject(saved); }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            that(((subclass.Saved) in.readObject()).describe().equals("saved ok"), "a serialization round trip keeps the field");
        }
        Field f = subclass.Saved.class.getDeclaredField("name");
        f.setAccessible(true);
        f.set(saved, null);
        try { saved.describe(); that(false, "a null in a non-null field was read as a value"); }
        catch (uira.rt.BoundaryViolation e) { that(e.getMessage().contains("Saved.name"), "an unset field is stopped at its read: " + e.getMessage()); }
        System.out.println("SubclassCaller: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
